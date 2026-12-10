package com.cineswift.booking.internal.service;

import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.dto.hold.SeatQuoteResponse;
import com.cineswift.booking.api.exception.HoldAccessDeniedException;
import com.cineswift.booking.api.exception.HoldNotFoundException;
import com.cineswift.booking.api.exception.InvalidHoldStateException;
import com.cineswift.booking.api.exception.SeatUnavailableException;
import com.cineswift.booking.api.exception.ShowPricingMissingException;
import com.cineswift.booking.api.model.ShowInventoryStatus;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.booking.internal.entity.ShowInventory;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
import com.cineswift.booking.internal.model.HoldSeatQuote;
import com.cineswift.booking.internal.model.HoldSession;
import com.cineswift.booking.internal.repository.BookingRepository;
import com.cineswift.booking.internal.repository.ShowInventoryRepository;
import com.cineswift.booking.internal.repository.ShowSectionPriceRepository;
import com.cineswift.common.exception.ConflictException;
import com.cineswift.show.api.dto.ShowResponse;
import com.cineswift.show.api.model.ShowStatus;
import com.cineswift.show.api.service.ShowService;
import com.cineswift.theatre.api.dto.SeatResponse;
import com.cineswift.theatre.api.dto.SectionResponse;
import com.cineswift.theatre.api.service.SeatService;
import com.cineswift.theatre.api.service.SectionService;
import lombok.extern.slf4j.Slf4j;
import com.cineswift.booking.internal.redis.InventoryCacheEvictor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@Slf4j
public class HoldServiceImpl implements HoldService {

    private final ShowInventoryRepository showInventoryRepository;
    private final ShowService showService;
    private final SeatService seatService;
    private final SectionService sectionService;
    private final ShowSectionPriceRepository showSectionPriceRepository;
    private final InventoryCacheEvictor inventoryCacheEvictor;
    private final HoldAcquisitionAttemptService holdAcquisitionAttemptService;
    private final Clock clock;
    private final ShowInventoryStatusHelper inventoryStatusHelper;
    private final BookingRepository bookingRepository;

    public HoldServiceImpl(
            ShowInventoryRepository showInventoryRepository,
            ShowService showService,
            SeatService seatService,
            SectionService sectionService,
            ShowSectionPriceRepository showSectionPriceRepository,
            InventoryCacheEvictor inventoryCacheEvictor,
            HoldAcquisitionAttemptService holdAcquisitionAttemptService) {
        this(showInventoryRepository, showService, seatService, sectionService, showSectionPriceRepository,
                inventoryCacheEvictor, holdAcquisitionAttemptService,
                Clock.system(ZoneId.of("Asia/Kolkata")), null, null);
    }

    @Autowired
    public HoldServiceImpl(
            ShowInventoryRepository showInventoryRepository,
            ShowService showService,
            SeatService seatService,
            SectionService sectionService,
            ShowSectionPriceRepository showSectionPriceRepository,
            InventoryCacheEvictor inventoryCacheEvictor,
            HoldAcquisitionAttemptService holdAcquisitionAttemptService,
            Clock clock,
            ShowInventoryStatusHelper inventoryStatusHelper,
            @Autowired(required = false) BookingRepository bookingRepository) {
        this.showInventoryRepository = showInventoryRepository;
        this.showService = showService;
        this.seatService = seatService;
        this.sectionService = sectionService;
        this.showSectionPriceRepository = showSectionPriceRepository;
        this.inventoryCacheEvictor = inventoryCacheEvictor;
        this.holdAcquisitionAttemptService = holdAcquisitionAttemptService;
        this.clock = clock;
        this.inventoryStatusHelper = inventoryStatusHelper;
        this.bookingRepository = bookingRepository;
    }

    @Override
    public HoldResponse acquireHold(Long showId, Long authenticatedUserId, List<Long> seatIds) {
        if (showId == null || authenticatedUserId == null) {
            throw new IllegalArgumentException("Show ID and User ID must not be null");
        }
        if (seatIds == null || seatIds.isEmpty()) {
            throw new IllegalArgumentException("Seat IDs must not be empty");
        }
        for (Long seatId : seatIds) {
            if (seatId == null || seatId <= 0) {
                throw new IllegalArgumentException("Invalid seat ID: " + seatId);
            }
        }
        if (seatIds.size() != seatIds.stream().distinct().count()) {
            throw new IllegalArgumentException("Duplicate seat IDs provided");
        }
        if (seatIds.size() > 10) {
            throw new IllegalArgumentException("Maximum of 10 seats allowed per hold");
        }

        int maxAttempts = 2;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                return holdAcquisitionAttemptService.attemptAcquireHold(showId, authenticatedUserId, seatIds);
            } catch (IncompleteHoldGroupRetryableException e) {
                log.warn("Hold acquisition attempt {} encountered incomplete hold group for show {} seats {}: {}",
                        attempt, showId, seatIds, e.getMessage());
                if (attempt == maxAttempts) {
                    throw new SeatUnavailableException("Unable to acquire hold due to concurrent seat modifications; please retry");
                }
            }
        }
        throw new SeatUnavailableException("Unable to acquire hold due to concurrent seat modifications; please retry");
    }

    @Override
    @Transactional(noRollbackFor = HoldNotFoundException.class)
    public void releaseHold(Long showId, String holdId, Long authenticatedUserId) {
        if (showId == null || holdId == null || authenticatedUserId == null) {
            throw new IllegalArgumentException("Show ID, Hold ID, and User ID must not be null");
        }

        List<ShowInventory> rows = showInventoryRepository.findByShowIdAndHoldIdForUpdate(showId, holdId);
        if (rows.isEmpty()) {
            throw new HoldNotFoundException("Hold session not found or already expired: " + holdId);
        }

        ShowInventory first = rows.getFirst();
        if (!first.getHeldByUserId().equals(authenticatedUserId)) {
            throw new HoldAccessDeniedException("Hold does not belong to user " + authenticatedUserId);
        }

        Instant now = Instant.now(effectiveClock());
        for (ShowInventory row : rows) {
            if (row.getStatus() == ShowInventoryStatus.BOOKED) {
                throw new InvalidHoldStateException("Hold is already booked");
            }
            if (row.getStatus() != ShowInventoryStatus.HELD) {
                throw new InvalidHoldStateException("Hold is in an invalid state for release");
            }
            if (row.getHoldExpiresAt() == null || !row.getHoldExpiresAt().isAfter(now)) {
                reclaimExpiredHoldGroup(holdId);
                showInventoryRepository.flush();
                registerCacheEviction(showId);
                throw new HoldNotFoundException("Hold session expired: " + holdId);
            }
        }

        releaseHeldRows(showId, rows);
        showInventoryRepository.saveAll(rows);

        registerCacheEviction(showId);

        log.info("Released hold {} for show {} with {} seats by user {}", holdId, showId, rows.size(), authenticatedUserId);
    }

    @Override
    @Transactional(readOnly = true)
    public HoldSession getHoldSession(Long showId, String holdId, Long authenticatedUserId) {
        if (showId == null || holdId == null || authenticatedUserId == null) {
            throw new IllegalArgumentException("Show ID, Hold ID, and User ID must not be null");
        }

        List<ShowInventory> rows = showInventoryRepository.findByShowIdAndHoldId(showId, holdId);
        if (rows.isEmpty()) {
            if (bookingRepository != null) {
                java.util.Optional<com.cineswift.booking.internal.entity.Booking> bookingOpt = bookingRepository.findByHoldId(holdId);
                if (bookingOpt.isPresent()) {
                    com.cineswift.booking.internal.entity.Booking booking = bookingOpt.get();
                    if (!booking.getUserId().equals(authenticatedUserId)) {
                        throw new HoldAccessDeniedException("Hold does not belong to user " + authenticatedUserId);
                    }
                    return HoldSession.builder()
                            .holdId(holdId)
                            .userId(authenticatedUserId)
                            .showId(showId)
                            .status("CONVERTED")
                            .seatIds(List.of())
                            .quotes(List.of())
                            .totalAmount(booking.getTotalAmount() != null ? booking.getTotalAmount().toPlainString() : "0.00")
                            .expiresAt(Instant.now().toEpochMilli())
                            .build();
                }
            }
            throw new HoldNotFoundException("Hold session not found or already expired: " + holdId);
        }

        ShowInventory first = rows.getFirst();
        if (!first.getHeldByUserId().equals(authenticatedUserId)) {
            throw new HoldAccessDeniedException("Hold does not belong to user " + authenticatedUserId);
        }

        if (first.getHoldExpiresAt() == null || !first.getHoldExpiresAt().isAfter(Instant.now(effectiveClock()))) {
            throw new HoldNotFoundException("Hold session not found or already expired: " + holdId);
        }

        List<Long> seatIds = rows.stream().map(ShowInventory::getSeatId).sorted().toList();
        List<ShowSectionPrice> pricingList = showSectionPriceRepository.findByShowIdOrderBySectionIdAsc(showId);
        Map<Long, BigDecimal> sectionPriceMap = pricingList.stream()
                .collect(Collectors.toMap(ShowSectionPrice::getSectionId, ShowSectionPrice::getPrice));

        List<HoldSeatQuote> quotes = new ArrayList<>(seatIds.size());
        BigDecimal totalAmount = BigDecimal.ZERO;
        for (Long seatId : seatIds) {
            SeatResponse seat = seatService.getSeat(seatId);
            BigDecimal price = sectionPriceMap.get(seat.getSectionId());
            if (price == null) {
                throw new ShowPricingMissingException("Pricing not configured for section " + seat.getSectionId() + " in show " + showId);
            }
            quotes.add(HoldSeatQuote.builder()
                    .seatId(seatId)
                    .sectionId(seat.getSectionId())
                    .price(price.setScale(2, RoundingMode.UNNECESSARY).toPlainString())
                    .build());
            totalAmount = totalAmount.add(price);
        }

        return HoldSession.builder()
                .holdId(holdId)
                .userId(authenticatedUserId)
                .showId(showId)
                .status("HELD")
                .seatIds(seatIds)
                .quotes(quotes)
                .totalAmount(totalAmount.setScale(2, RoundingMode.UNNECESSARY).toPlainString())
                .expiresAt(first.getHoldExpiresAt().toEpochMilli())
                .build();
    }

    @Override
    @Transactional
    public void compensateFailedHoldAcquisition(Long showId, String holdId, Long userId, List<Long> seatIds) {
        try {
            List<ShowInventory> rows = showInventoryRepository.findByShowIdAndHoldIdForUpdate(showId, holdId);
            List<ShowInventory> userHeldRows = rows.stream()
                    .filter(row -> row.getStatus() == ShowInventoryStatus.HELD && userId.equals(row.getHeldByUserId()))
                    .toList();
            releaseHeldRows(showId, userHeldRows);
            showInventoryRepository.saveAll(userHeldRows);
        } catch (Exception e) {
            log.warn("Failed to compensate DB hold {}: {}", holdId, e.getMessage());
        }

        try {
            inventoryCacheEvictor.evict(showId);
        } catch (Exception e) {
            log.warn("Redis compensation cache eviction failed (ignoring): {}", e.getMessage());
        }
    }

    @Override
    @Transactional(readOnly = true)
    public long getActiveHoldsCount(Long showId) {
        return showInventoryRepository.countActiveHoldsForShow(showId, Instant.now(effectiveClock()));
    }

    @Override
    @Transactional
    public void invalidateShowHolds(Long showId) {
        List<ShowInventory> heldRows = showInventoryRepository.findByShowIdAndStatus(showId, ShowInventoryStatus.HELD);
        releaseHeldRows(showId, heldRows);
        showInventoryRepository.saveAll(heldRows);

        try {
            inventoryCacheEvictor.evict(showId);
        } catch (Exception e) {
            log.warn("Redis cache eviction failed on invalidateShowHolds (ignoring for resilience): {}", e.getMessage());
        }
    }

    private void reclaimExpiredHoldGroup(String holdId) {
        List<ShowInventory> holdRows = showInventoryRepository.findByHoldIdForUpdate(holdId);
        List<ShowInventory> heldRows = holdRows.stream()
                .filter(r -> r.getStatus() == ShowInventoryStatus.HELD)
                .toList();
        if (!heldRows.isEmpty()) {
            releaseHeldRows(heldRows.getFirst().getShowId(), heldRows);
            showInventoryRepository.saveAll(heldRows);
        }
        log.info("Reclaimed {} expired inventory rows for hold {}", holdRows.size(), holdId);
    }

    private void releaseHeldRows(Long showId, List<ShowInventory> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        if (inventoryStatusHelper != null) {
            inventoryStatusHelper.releaseInventoryRowsRespectingParentStatus(showId, rows);
        } else {
            for (ShowInventory row : rows) {
                row.setStatus(ShowInventoryStatus.AVAILABLE);
                row.setHoldId(null);
                row.setHeldByUserId(null);
                row.setHoldExpiresAt(null);
            }
        }
    }

    private void registerCacheEviction(Long showId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    try {
                        inventoryCacheEvictor.evict(showId);
                    } catch (Exception e) {
                        log.warn("Post-commit cache eviction failed: {}", e.getMessage());
                    }
                }
            });
        }
    }

    private Clock effectiveClock() {
        return clock != null ? clock : Clock.system(ZoneId.of("Asia/Kolkata"));
    }
}
