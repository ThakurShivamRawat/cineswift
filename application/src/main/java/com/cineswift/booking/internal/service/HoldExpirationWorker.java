package com.cineswift.booking.internal.service;

import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.api.model.ShowInventoryStatus;
import com.cineswift.booking.internal.entity.Booking;
import com.cineswift.booking.internal.entity.ShowInventory;
import com.cineswift.booking.internal.repository.BookingRepository;
import com.cineswift.booking.internal.repository.ShowInventoryRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

@Service
@Slf4j
public class HoldExpirationWorker {

    private final ShowInventoryRepository showInventoryRepository;
    private final ShowInventoryStatusHelper inventoryStatusHelper;
    private final BookingRepository bookingRepository;
    private final Clock clock;

    public HoldExpirationWorker(
            ShowInventoryRepository showInventoryRepository,
            ShowInventoryStatusHelper inventoryStatusHelper,
            BookingRepository bookingRepository) {
        this(showInventoryRepository, inventoryStatusHelper, bookingRepository, Clock.system(ZoneId.of("Asia/Kolkata")));
    }

    @Autowired
    public HoldExpirationWorker(
            ShowInventoryRepository showInventoryRepository,
            ShowInventoryStatusHelper inventoryStatusHelper,
            BookingRepository bookingRepository,
            Clock clock) {
        this.showInventoryRepository = showInventoryRepository;
        this.inventoryStatusHelper = inventoryStatusHelper;
        this.bookingRepository = bookingRepository;
        this.clock = clock;
    }

    private Clock effectiveClock() {
        return clock != null ? clock : Clock.system(ZoneId.of("Asia/Kolkata"));
    }

    /**
     * Reclaims an entire expired hold group in an isolated REQUIRES_NEW transaction.
     * Strictly acquires PostgreSQL pessimistic locks in ascending seat-ID order
     * and registers post-commit Redis cache eviction.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public HoldExpirationResult reclaimSingleHoldGroup(String holdId) {
        if (holdId == null || holdId.isBlank()) {
            return HoldExpirationResult.SKIPPED;
        }

        List<ShowInventory> holdRows = showInventoryRepository.findByHoldIdForUpdate(holdId);
        if (holdRows.isEmpty()) {
            log.debug("Hold {} has no associated show_inventory rows; skipping expiration", holdId);
            return HoldExpirationResult.SKIPPED;
        }

        // 1. Recheck state under lock: preserve BOOKED records and never touch booking inventory
        boolean hasBooked = holdRows.stream().anyMatch(r -> r.getStatus() == ShowInventoryStatus.BOOKED);
        if (hasBooked) {
            log.warn("Hold {} contains BOOKED inventory rows; skipping reclamation to protect booking integrity", holdId);
            return HoldExpirationResult.SKIPPED;
        }

        if (bookingRepository != null) {
            Optional<Booking> activeBooking = bookingRepository.findByHoldId(holdId);
            if (activeBooking.isPresent()) {
                BookingStatus bStatus = activeBooking.get().getBookingStatus();
                if (bStatus == BookingStatus.CONFIRMED || bStatus == BookingStatus.PENDING_PAYMENT) {
                    log.warn("Hold {} is associated with active booking {} in status {}; skipping reclamation",
                            holdId, activeBooking.get().getBookingId(), bStatus);
                    return HoldExpirationResult.SKIPPED;
                }
            }
        }

        boolean anyNonHeld = holdRows.stream().anyMatch(r -> r.getStatus() != ShowInventoryStatus.HELD);
        if (anyNonHeld) {
            log.debug("Hold {} contains non-HELD inventory rows; skipping expiration", holdId);
            return HoldExpirationResult.SKIPPED;
        }

        Instant now = Instant.now(effectiveClock());
        boolean anyNotExpired = holdRows.stream()
                .anyMatch(r -> r.getHoldExpiresAt() != null && r.getHoldExpiresAt().isAfter(now));
        if (anyNotExpired) {
            log.debug("Hold {} has not reached expiry yet (now: {}); skipping expiration", holdId, now);
            return HoldExpirationResult.SKIPPED;
        }

        // 2. Validate complete group integrity (consistent holdId, owner, showId, expiry)
        ShowInventory first = holdRows.getFirst();
        Long showId = first.getShowId();
        Long heldByUserId = first.getHeldByUserId();
        Instant holdExpiresAt = first.getHoldExpiresAt();

        for (ShowInventory row : holdRows) {
            if (!Objects.equals(row.getShowId(), showId)
                    || !Objects.equals(row.getHeldByUserId(), heldByUserId)
                    || !Objects.equals(row.getHoldExpiresAt(), holdExpiresAt)) {
                log.error("Group integrity inconsistency detected for hold {}: mismatched showId/owner/expiry across rows! Failing safely.", holdId);
                return HoldExpirationResult.FAILED;
            }
        }

        // 3. Reclaim complete group respecting current parent eligibility
        if (inventoryStatusHelper != null) {
            inventoryStatusHelper.releaseInventoryRowsRespectingParentStatus(showId, holdRows);
        } else {
            for (ShowInventory r : holdRows) {
                r.setStatus(ShowInventoryStatus.AVAILABLE);
                r.setHoldId(null);
                r.setHeldByUserId(null);
                r.setHoldExpiresAt(null);
            }
        }

        showInventoryRepository.saveAll(holdRows);

        // 4. Register post-commit cache eviction (strictly after PostgreSQL commit)
        if (inventoryStatusHelper != null) {
            inventoryStatusHelper.registerAfterCommitCacheEviction(showId);
        }

        log.info("HoldExpirationWorker successfully reclaimed complete expired hold {} ({} seats) for show {}",
                holdId, holdRows.size(), showId);
        return HoldExpirationResult.RECLAIMED;
    }
}
