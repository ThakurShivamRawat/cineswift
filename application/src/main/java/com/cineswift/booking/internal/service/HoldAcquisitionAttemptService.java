package com.cineswift.booking.internal.service;

import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.dto.hold.SeatQuoteResponse;
import com.cineswift.booking.api.exception.SeatUnavailableException;
import com.cineswift.booking.api.exception.ShowPricingMissingException;
import com.cineswift.booking.api.model.ShowInventoryStatus;
import com.cineswift.booking.internal.entity.ShowInventory;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
import com.cineswift.booking.internal.redis.InventoryCacheEvictor;
import com.cineswift.booking.internal.repository.ShowInventoryRepository;
import com.cineswift.booking.internal.repository.ShowSectionPriceRepository;
import com.cineswift.common.exception.ConflictException;
import com.cineswift.schedule.api.dto.ScheduleResponse;
import com.cineswift.schedule.api.model.ScheduleStatus;
import com.cineswift.schedule.api.service.ScheduleService;
import com.cineswift.show.api.dto.ShowResponse;
import com.cineswift.show.api.exception.ShowNotFoundException;
import com.cineswift.show.api.model.ShowStatus;
import com.cineswift.show.api.service.ShowService;
import com.cineswift.theatre.api.dto.SeatResponse;
import com.cineswift.theatre.api.dto.SectionResponse;
import com.cineswift.theatre.api.model.SeatStatus;
import com.cineswift.theatre.api.model.SectionStatus;
import com.cineswift.theatre.api.service.AuditoriumService;
import com.cineswift.theatre.api.service.SeatService;
import com.cineswift.theatre.api.service.SectionService;
import com.cineswift.theatre.api.service.TheatreService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Executes a single transactional hold acquisition attempt with strict global row-locking
 * in ascending seat_id order and post-lock completeness validation.
 *
 * <p>Always starts a fresh transaction ({@code Propagation.REQUIRES_NEW}) so that any
 * {@link IncompleteHoldGroupRetryableException} rolls back the attempt completely, allowing
 * the coordinator to retry in a clean, isolated transaction.</p>
 */
@Service
@Slf4j
public class HoldAcquisitionAttemptService {

    private final ShowInventoryRepository showInventoryRepository;
    private final ShowService showService;
    private final SeatService seatService;
    private final SectionService sectionService;
    private final TheatreService theatreService;
    private final AuditoriumService auditoriumService;
    private final ScheduleService scheduleService;
    private final ShowSectionPriceRepository showSectionPriceRepository;
    private final InventoryCacheEvictor inventoryCacheEvictor;
    private final Clock clock;
    private final ShowInventoryStatusHelper inventoryStatusHelper;
    private final com.cineswift.booking.api.service.ReservationSettingsService reservationSettingsService;
    private final HoldExpirationScheduler holdExpirationScheduler;

    public HoldAcquisitionAttemptService(
            ShowInventoryRepository showInventoryRepository,
            ShowService showService,
            SeatService seatService,
            SectionService sectionService,
            TheatreService theatreService,
            AuditoriumService auditoriumService,
            ScheduleService scheduleService,
            ShowSectionPriceRepository showSectionPriceRepository,
            InventoryCacheEvictor inventoryCacheEvictor,
            Clock clock) {
        this(showInventoryRepository, showService, seatService, sectionService, theatreService,
                auditoriumService, scheduleService, showSectionPriceRepository, inventoryCacheEvictor, clock, null);
    }

    public HoldAcquisitionAttemptService(
            ShowInventoryRepository showInventoryRepository,
            ShowService showService,
            SeatService seatService,
            SectionService sectionService,
            TheatreService theatreService,
            AuditoriumService auditoriumService,
            ScheduleService scheduleService,
            ShowSectionPriceRepository showSectionPriceRepository,
            InventoryCacheEvictor inventoryCacheEvictor,
            Clock clock,
            ShowInventoryStatusHelper inventoryStatusHelper) {
        this(showInventoryRepository, showService, seatService, sectionService, theatreService,
                auditoriumService, scheduleService, showSectionPriceRepository, inventoryCacheEvictor, clock, inventoryStatusHelper, null, null);
    }

    @Autowired
    public HoldAcquisitionAttemptService(
            ShowInventoryRepository showInventoryRepository,
            ShowService showService,
            SeatService seatService,
            SectionService sectionService,
            TheatreService theatreService,
            AuditoriumService auditoriumService,
            ScheduleService scheduleService,
            ShowSectionPriceRepository showSectionPriceRepository,
            InventoryCacheEvictor inventoryCacheEvictor,
            Clock clock,
            ShowInventoryStatusHelper inventoryStatusHelper,
            @Autowired(required = false) com.cineswift.booking.api.service.ReservationSettingsService reservationSettingsService,
            @Autowired(required = false) HoldExpirationScheduler holdExpirationScheduler) {
        this.showInventoryRepository = showInventoryRepository;
        this.showService = showService;
        this.seatService = seatService;
        this.sectionService = sectionService;
        this.theatreService = theatreService;
        this.auditoriumService = auditoriumService;
        this.scheduleService = scheduleService;
        this.showSectionPriceRepository = showSectionPriceRepository;
        this.inventoryCacheEvictor = inventoryCacheEvictor;
        this.clock = clock;
        this.inventoryStatusHelper = inventoryStatusHelper;
        this.reservationSettingsService = reservationSettingsService;
        this.holdExpirationScheduler = holdExpirationScheduler;
    }

    @Value("${cineswift.hold.ttl-seconds:600}")
    private long holdTtlSeconds = 600L;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public HoldResponse attemptAcquireHold(Long showId, Long authenticatedUserId, List<Long> seatIds) {
        if (seatIds == null || seatIds.isEmpty()) {
            throw new IllegalArgumentException("Seat IDs must not be empty");
        }
        if (seatIds.size() > 10) {
            throw new IllegalArgumentException("Maximum of 10 seats allowed per hold");
        }

        // 1. Directional locking: Theatre (SHARE) -> Schedule (SHARE) -> Auditorium (SHARE) -> Section (SHARE) -> Seat (SHARE) -> Show (SHARE)
        ShowResponse initialShow = showService.findHistoricalShowById(showId)
                .orElseThrow(() -> new ShowNotFoundException(showId));
        ScheduleResponse schedule = scheduleService.getScheduleById(initialShow.getScheduleId());
        Long theatreId = schedule.getTheatreId();

        theatreService.lockTheatreForShare(theatreId);
        scheduleService.lockScheduleForShare(schedule.getScheduleId());
        auditoriumService.lockAuditoriumForShare(initialShow.getAuditoriumId());

        List<Long> sortedRequestedSeatIds = seatIds.stream().sorted().toList();

        // 2. Resolve requested seats, lock sections in ascending sectionId order, lock seats in ascending seatId order
        List<SeatResponse> preLoadedSeats = sortedRequestedSeatIds.stream()
                .map(seatService::getSeat)
                .toList();

        List<Long> distinctSectionIds = preLoadedSeats.stream()
                .map(SeatResponse::getSectionId)
                .distinct()
                .sorted()
                .toList();

        Map<Long, SectionResponse> lockedSectionMap = new HashMap<>();
        for (Long secId : distinctSectionIds) {
            SectionResponse sec = sectionService.lockSectionForShare(secId);
            if (!sec.getAuditoriumId().equals(initialShow.getAuditoriumId())) {
                throw new IllegalArgumentException("Section " + secId + " does not belong to auditorium " + initialShow.getAuditoriumId());
            }
            if (sec.getSectionStatus() != SectionStatus.ACTIVE) {
                throw new ConflictException("Section " + secId + " is " + sec.getSectionStatus() + " and cannot be held");
            }
            lockedSectionMap.put(secId, sec);
        }

        Map<Long, SeatResponse> seatMap = new HashMap<>();
        for (Long seatId : sortedRequestedSeatIds) {
            SeatResponse lockedSeat = seatService.lockSeatForShare(seatId);
            if (!lockedSectionMap.containsKey(lockedSeat.getSectionId())) {
                throw new IllegalArgumentException("Seat " + seatId + " does not belong to auditorium " + initialShow.getAuditoriumId());
            }
            if (lockedSeat.getSeatStatus() != SeatStatus.ACTIVE) {
                throw new ConflictException("Seat " + seatId + " is " + lockedSeat.getSeatStatus() + " and cannot be held");
            }
            seatMap.put(seatId, lockedSeat);
        }

        ShowResponse show = showService.lockShowForHoldAcquisition(showId);

        if (!show.getScheduleId().equals(schedule.getScheduleId()) || !show.getAuditoriumId().equals(initialShow.getAuditoriumId())) {
            throw new ConflictException("Show associations changed concurrently; please retry");
        }
        if (show.getShowStatus() != ShowStatus.SCHEDULED) {
            throw new ConflictException("Show is not open for booking/holds (status: " + show.getShowStatus() + ")");
        }

        // Schedule Status Gate
        if (schedule.getScheduleStatus() != ScheduleStatus.ACTIVE) {
            throw new ConflictException(String.format(
                    "Cannot acquire hold for schedule %d with status: %s",
                    schedule.getScheduleId(), schedule.getScheduleStatus()));
        }

        if (inventoryStatusHelper != null) {
            inventoryStatusHelper.validateActiveMovieAndProjection(show);
        }

        // Booking Start Date Gate (Asia/Kolkata)
        LocalDate currentDate = LocalDate.now(clock);
        if (currentDate.isBefore(schedule.getBookingStartDate())) {
            throw new ConflictException(String.format(
                    "Booking has not opened yet for this schedule (booking opens: %s, current date: %s)",
                    schedule.getBookingStartDate(), currentDate));
        }

        // Show Start Time Cutoff (Asia/Kolkata)
        LocalDateTime currentDateTime = LocalDateTime.now(clock);
        LocalDateTime showStartDateTime = LocalDateTime.of(show.getShowDate(), show.getShowStartTime());
        if (!currentDateTime.isBefore(showStartDateTime)) {
            throw new ConflictException(String.format(
                    "Cannot acquire hold because show %d has already started (start time: %s, current time: %s)",
                    showId, showStartDateTime, currentDateTime));
        }

        // 3. Validate pricing completeness across all eligible sections and compute quotes
        List<ShowSectionPrice> pricingList = showSectionPriceRepository.findByShowIdOrderBySectionIdAsc(showId);
        Map<Long, BigDecimal> sectionPriceMap = pricingList.stream()
                .collect(Collectors.toMap(ShowSectionPrice::getSectionId, ShowSectionPrice::getPrice));
        if (inventoryStatusHelper != null) {
            inventoryStatusHelper.ensureAllEligibleSectionsPriced(showId, show.getAuditoriumId(), sectionPriceMap);
        }

        List<SeatQuoteResponse> quoteResponses = new ArrayList<>(sortedRequestedSeatIds.size());
        BigDecimal totalAmount = BigDecimal.ZERO;

        for (Long seatId : sortedRequestedSeatIds) {
            SeatResponse seat = seatMap.get(seatId);
            BigDecimal price = sectionPriceMap.get(seat.getSectionId());
            if (price == null) {
                throw new ShowPricingMissingException("Pricing not configured for section " + seat.getSectionId() + " in show " + showId);
            }
            quoteResponses.add(SeatQuoteResponse.builder()
                    .seatId(seatId)
                    .sectionId(seat.getSectionId())
                    .price(price)
                    .build());
            totalAmount = totalAmount.add(price);
        }

        // 4. Pre-Discovery: Discover ALL hold groups currently associated with requested seats
        List<String> preDiscoveredHoldIds = showInventoryRepository.findHoldIdsByShowIdAndSeatIdIn(showId, sortedRequestedSeatIds);
        List<Long> preDiscoveredSeats = preDiscoveredHoldIds.isEmpty() ? List.of() :
                showInventoryRepository.findSeatIdsByShowIdAndHoldIdIn(showId, preDiscoveredHoldIds);

        Set<Long> candidateSeatIds = new TreeSet<>(sortedRequestedSeatIds);
        candidateSeatIds.addAll(preDiscoveredSeats);

        // 5. Single Pessimistic Row Locking Query on candidate seats in strict ascending order
        List<ShowInventory> lockedRows = showInventoryRepository.findByShowIdAndSeatIdInForUpdate(
                showId, candidateSeatIds.stream().toList());

        Map<Long, ShowInventory> lockedBySeatId = lockedRows.stream()
                .collect(Collectors.toMap(ShowInventory::getSeatId, Function.identity()));

        for (Long seatId : sortedRequestedSeatIds) {
            if (!lockedBySeatId.containsKey(seatId)) {
                throw new IllegalArgumentException("Seat " + seatId + " does not exist in show inventory");
            }
        }

        // 6. Current Hold-Group Revalidation under lock
        Instant now = Instant.now(effectiveClock());
        Set<String> expiredHoldIdsToReclaim = new HashSet<>();

        for (Long seatId : sortedRequestedSeatIds) {
            ShowInventory row = lockedBySeatId.get(seatId);
            if (row.getStatus() == ShowInventoryStatus.INACTIVE) {
                throw new SeatUnavailableException("One or more selected seats are inactive");
            }
            if (row.getStatus() == ShowInventoryStatus.BOOKED) {
                throw new SeatUnavailableException("One or more selected seats are already booked");
            }
            if (row.getStatus() == ShowInventoryStatus.HELD) {
                if (row.getHoldExpiresAt() != null && row.getHoldExpiresAt().isAfter(now)) {
                    throw new SeatUnavailableException("One or more selected seats are already held");
                } else if (row.getHoldId() != null) {
                    expiredHoldIdsToReclaim.add(row.getHoldId());
                }
            }
        }

        // Verify completeness of every expired hold group to be reclaimed
        for (String holdIdToReclaim : expiredHoldIdsToReclaim) {
            List<Long> authoritativeGroupSeats = showInventoryRepository.findSeatIdsByShowIdAndHoldIdIn(showId, List.of(holdIdToReclaim));
            for (Long groupSeatId : authoritativeGroupSeats) {
                if (!lockedBySeatId.containsKey(groupSeatId)) {
                    // Group member missing from lock set: abort attempt to trigger fresh-transaction retry
                    throw new IncompleteHoldGroupRetryableException(String.format(
                            "Expired hold group %s incomplete under lock: seat %d not locked", holdIdToReclaim, groupSeatId));
                }
            }
        }

        // 7. Atomic Multi-Seat Hold Reclamation for all complete expired hold groups
        if (!expiredHoldIdsToReclaim.isEmpty()) {
            List<ShowInventory> rowsToRelease = new ArrayList<>();
            for (String holdIdToReclaim : expiredHoldIdsToReclaim) {
                List<Long> authoritativeGroupSeats = showInventoryRepository.findSeatIdsByShowIdAndHoldIdIn(showId, List.of(holdIdToReclaim));
                for (Long groupSeatId : authoritativeGroupSeats) {
                    ShowInventory r = lockedBySeatId.get(groupSeatId);
                    if (r != null && r.getStatus() == ShowInventoryStatus.HELD) {
                        rowsToRelease.add(r);
                    }
                }
            }
            if (inventoryStatusHelper != null) {
                inventoryStatusHelper.releaseInventoryRowsRespectingParentStatus(showId, rowsToRelease);
            } else {
                for (ShowInventory r : rowsToRelease) {
                    r.setStatus(ShowInventoryStatus.AVAILABLE);
                    r.setHoldId(null);
                    r.setHeldByUserId(null);
                    r.setHoldExpiresAt(null);
                }
            }
            log.info("Reclaimed complete expired inventory rows for hold IDs {}", expiredHoldIdsToReclaim);
        }

        // 8. Verify all requested seats are now AVAILABLE
        for (Long seatId : sortedRequestedSeatIds) {
            ShowInventory row = lockedBySeatId.get(seatId);
            if (row.getStatus() != ShowInventoryStatus.AVAILABLE) {
                throw new SeatUnavailableException("One or more selected seats are already held");
            }
        }

        // 9. Transition target seats to HELD
        String holdId = UUID.randomUUID().toString();
        long ttlSeconds = reservationSettingsService != null
                ? reservationSettingsService.getHoldDurationSeconds()
                : holdTtlSeconds;
        Instant expiresAt = now.plusSeconds(ttlSeconds);

        for (Long seatId : sortedRequestedSeatIds) {
            ShowInventory row = lockedBySeatId.get(seatId);
            row.setStatus(ShowInventoryStatus.HELD);
            row.setHoldId(holdId);
            row.setHeldByUserId(authenticatedUserId);
            row.setHoldExpiresAt(expiresAt);
        }
        showInventoryRepository.saveAll(lockedRows);

        // 10. Register post-commit cache eviction and expiry-time task dispatch
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    try {
                        inventoryCacheEvictor.evict(showId);
                    } catch (Exception e) {
                        log.warn("Post-commit cache eviction failed: {}", e.getMessage());
                    }
                    if (holdExpirationScheduler != null) {
                        try {
                            holdExpirationScheduler.scheduleHoldExpiration(holdId, expiresAt);
                        } catch (Exception e) {
                            log.warn("Failed to schedule hold expiration for hold {}: {}", holdId, e.getMessage());
                        }
                    }
                }
            });
        }

        log.info("Acquired hold {} for show {} with {} seats for user {}",
                holdId, showId, sortedRequestedSeatIds.size(), authenticatedUserId);

        return HoldResponse.builder()
                .holdId(holdId)
                .showId(showId)
                .userId(authenticatedUserId)
                .seatIds(sortedRequestedSeatIds)
                .quotes(quoteResponses)
                .totalAmount(totalAmount)
                .expiresAt(expiresAt)
                .build();
    }

    private Clock effectiveClock() {
        return clock != null ? clock : Clock.system(ZoneId.of("Asia/Kolkata"));
    }
}
