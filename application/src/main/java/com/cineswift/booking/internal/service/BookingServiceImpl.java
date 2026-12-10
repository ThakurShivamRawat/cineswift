package com.cineswift.booking.internal.service;

import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.dto.booking.BookingSeatResponse;
import com.cineswift.booking.api.dto.booking.CancelBookingRequest;
import com.cineswift.booking.api.dto.booking.CreateBookingRequest;
import com.cineswift.booking.api.exception.HoldAccessDeniedException;
import com.cineswift.booking.api.exception.HoldNotFoundException;
import com.cineswift.booking.api.exception.InvalidHoldStateException;
import com.cineswift.booking.api.exception.ShowPricingMissingException;
import com.cineswift.booking.api.model.BookingSeatStatus;
import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.api.model.ShowInventoryStatus;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.booking.api.spi.BookingPaymentStatusProvider;
import com.cineswift.booking.internal.entity.Booking;
import com.cineswift.booking.internal.entity.BookingSeat;
import com.cineswift.booking.internal.entity.ShowInventory;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
import com.cineswift.booking.internal.redis.BookingRedisKeys;
import com.cineswift.booking.internal.repository.BookingRepository;
import com.cineswift.booking.internal.repository.BookingSeatRepository;
import com.cineswift.booking.internal.repository.ShowInventoryRepository;
import com.cineswift.booking.internal.repository.ShowSectionPriceRepository;
import com.cineswift.common.exception.ConflictException;
import com.cineswift.common.exception.ResourceNotFoundException;
import com.cineswift.notification.api.service.NotificationService;
import com.cineswift.schedule.api.dto.ScheduleResponse;
import com.cineswift.schedule.api.model.ScheduleStatus;
import com.cineswift.schedule.api.service.ScheduleService;
import com.cineswift.show.api.dto.ShowResponse;
import com.cineswift.show.api.model.ShowStatus;
import com.cineswift.show.api.service.ShowService;
import com.cineswift.theatre.api.dto.SeatResponse;
import com.cineswift.theatre.api.dto.SectionResponse;
import com.cineswift.theatre.api.service.AuditoriumService;
import com.cineswift.theatre.api.service.SeatService;
import com.cineswift.theatre.api.service.SectionService;
import com.cineswift.theatre.api.service.TheatreService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.cineswift.booking.internal.redis.InventoryCacheEvictor;
import com.cineswift.common.dto.PageResponse;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import com.cineswift.booking.api.spi.BookingCancellationHandler;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class BookingServiceImpl implements BookingService {

    private final BookingRepository bookingRepository;
    private final BookingSeatRepository bookingSeatRepository;
    private final ShowInventoryRepository showInventoryRepository;
    private final ShowService showService;
    private final SeatService seatService;
    private final SectionService sectionService;
    private final TheatreService theatreService;
    private final AuditoriumService auditoriumService;
    private final ScheduleService scheduleService;
    private final ShowSectionPriceRepository showSectionPriceRepository;
    private final InventoryCacheEvictor inventoryCacheEvictor;
    private final com.cineswift.common.observability.CineSwiftMetrics cineSwiftMetrics;
    private final List<BookingCancellationHandler> cancellationHandlers;
    private final Clock clock;
    private final BookingPaymentStatusProvider paymentStatusProvider;
    private final ShowInventoryStatusHelper inventoryStatusHelper;
    private final com.cineswift.booking.api.service.ReservationSettingsService reservationSettingsService;
    private final NotificationService notificationService;

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    private void refreshIfPresent(Object entity) {
        if (entityManager != null && entity != null) {
            try {
                entityManager.refresh(entity);
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    @Transactional(noRollbackFor = HoldNotFoundException.class)
    public BookingResponse createBooking(Long showId, CreateBookingRequest request, Long authenticatedUserId) {
        if (showId == null || request == null || request.getHoldId() == null || authenticatedUserId == null) {
            throw new IllegalArgumentException("Show ID, Hold ID, and User ID must not be null");
        }

        String holdId = request.getHoldId();

        // 1. Idempotency Check in PostgreSQL
        Optional<Booking> existingBooking = bookingRepository.findByHoldId(holdId);
        if (existingBooking.isPresent()) {
            Booking existing = existingBooking.get();
            if (!existing.getUserId().equals(authenticatedUserId)) {
                throw new ConflictException("Hold is already associated with another customer's booking");
            }
            if (!existing.getShowId().equals(showId)) {
                throw new ConflictException("Booking show mismatch");
            }
            List<BookingSeat> existingSeats = bookingSeatRepository.findByBookingId(existing.getBookingId());
            return toResponse(existing, existingSeats);
        }

        // 2. Discovery pre-read of seat IDs associated with this hold (no locks acquired)
        List<Long> holdSeatIds = showInventoryRepository.findSeatIdsByShowIdAndHoldIdIn(showId, List.of(holdId));

        // 3. Exact established directional lock hierarchy:
        // Theatre (SHARE) -> Schedule (SHARE) -> Auditorium (SHARE)
        ShowResponse initialShow = showService.findHistoricalShowById(showId)
                .orElseThrow(() -> new com.cineswift.show.api.exception.ShowNotFoundException(showId));
        ScheduleResponse schedule = scheduleService.getScheduleById(initialShow.getScheduleId());
        Long theatreId = schedule.getTheatreId();

        theatreService.lockTheatreForShare(theatreId);
        scheduleService.lockScheduleForShare(schedule.getScheduleId());
        auditoriumService.lockAuditoriumForShare(initialShow.getAuditoriumId());

        // Section (ascending ID, SHARE) -> Seat (ascending ID, SHARE)
        Map<Long, SectionResponse> lockedSectionMap = new java.util.HashMap<>();
        if (!holdSeatIds.isEmpty()) {
            List<SeatResponse> preLoadedSeats = holdSeatIds.stream().map(seatService::getSeat).toList();
            List<Long> distinctSectionIds = preLoadedSeats.stream()
                    .map(SeatResponse::getSectionId)
                    .distinct()
                    .sorted()
                    .toList();

            for (Long secId : distinctSectionIds) {
                SectionResponse sec = sectionService.lockSectionForShare(secId);
                if (!sec.getAuditoriumId().equals(initialShow.getAuditoriumId())) {
                    throw new IllegalArgumentException("Section " + secId + " does not belong to auditorium " + initialShow.getAuditoriumId());
                }
                if (sec.getSectionStatus() != com.cineswift.theatre.api.model.SectionStatus.ACTIVE) {
                    throw new ConflictException("Section " + secId + " is " + sec.getSectionStatus() + " and cannot be booked");
                }
                lockedSectionMap.put(secId, sec);
            }

            for (Long sId : holdSeatIds.stream().sorted().toList()) {
                SeatResponse lockedSeat = seatService.lockSeatForShare(sId);
                if (!lockedSectionMap.containsKey(lockedSeat.getSectionId())) {
                    throw new IllegalArgumentException("Seat " + sId + " does not belong to auditorium " + initialShow.getAuditoriumId());
                }
                if (lockedSeat.getSeatStatus() != com.cineswift.theatre.api.model.SeatStatus.ACTIVE) {
                    throw new ConflictException("Seat " + sId + " is " + lockedSeat.getSeatStatus() + " and cannot be booked");
                }
            }
        }

        // Show (SHARE)
        ShowResponse show = showService.lockShowForBooking(showId);

        if (!show.getScheduleId().equals(schedule.getScheduleId()) || !show.getAuditoriumId().equals(initialShow.getAuditoriumId())) {
            throw new ConflictException("Show associations changed concurrently; please retry");
        }
        if (!schedule.getTheatreId().equals(theatreId)) {
            throw new ConflictException("Schedule theatre association changed concurrently; please retry");
        }
        if (show.getShowStatus() != ShowStatus.SCHEDULED) {
            throw new ConflictException("Show is not open for booking (status: " + show.getShowStatus() + ")");
        }

        // Schedule Status Gate
        if (schedule.getScheduleStatus() != ScheduleStatus.ACTIVE) {
            throw new ConflictException(String.format(
                    "Cannot create booking for schedule %d with status: %s",
                    schedule.getScheduleId(), schedule.getScheduleStatus()));
        }

        // Movie, Movie Release, and Projection Status Gate
        inventoryStatusHelper.validateActiveMovieAndProjection(show);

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
                    "Cannot create booking because show %d has already started (start time: %s, current time: %s)",
                    showId, showStartDateTime, currentDateTime));
        }

        // 4. Deterministic Pessimistic Row Lock on show_inventory
        List<ShowInventory> inventoryRows = showInventoryRepository.findByShowIdAndHoldIdForUpdate(showId, holdId);
        if (inventoryRows.isEmpty()) {
            Optional<Booking> recoveredBooking = bookingRepository.findByHoldId(holdId);
            if (recoveredBooking.isPresent()) {
                Booking b = recoveredBooking.get();
                if (b.getUserId().equals(authenticatedUserId) && b.getShowId().equals(showId)) {
                    List<BookingSeat> seats = bookingSeatRepository.findByBookingId(b.getBookingId());
                    return toResponse(b, seats);
                }
            }
            cineSwiftMetrics.recordBookingConflict();
            throw new HoldNotFoundException("Hold session not found or already expired: " + holdId);
        }

        // 5. Enforce 10-seat limit
        if (inventoryRows.size() > 10) {
            throw new IllegalArgumentException("Hold contains more than maximum allowed seats (10)");
        }

        // 6. Validate Hold Ownership and State
        ShowInventory first = inventoryRows.getFirst();
        if (!first.getHeldByUserId().equals(authenticatedUserId)) {
            throw new HoldAccessDeniedException("Hold does not belong to user " + authenticatedUserId);
        }
        if (!first.getShowId().equals(showId)) {
            cineSwiftMetrics.recordBookingConflict();
            throw new ConflictException("Hold does not belong to show " + showId);
        }

        Instant now = Instant.now(effectiveClock());
        for (ShowInventory row : inventoryRows) {
            if (row.getStatus() == ShowInventoryStatus.BOOKED) {
                cineSwiftMetrics.recordBookingConflict();
                throw new InvalidHoldStateException("Hold is already booked");
            }
            if (row.getStatus() != ShowInventoryStatus.HELD) {
                cineSwiftMetrics.recordBookingConflict();
                throw new InvalidHoldStateException("Hold is not in a valid state for booking: " + row.getStatus());
            }
            if (row.getHoldExpiresAt() == null || !row.getHoldExpiresAt().isAfter(now)) {
                cineSwiftMetrics.recordBookingConflict();
                reclaimExpiredHoldGroup(holdId);
                inventoryStatusHelper.registerAfterCommitCacheEviction(showId);
                throw new HoldNotFoundException("Hold session expired: " + holdId);
            }
        }

        // 5. Calculate pricing from ShowSectionPrice (all eligible active sections must be priced)
        List<ShowSectionPrice> pricingList = showSectionPriceRepository.findByShowIdOrderBySectionIdAsc(showId);
        Map<Long, BigDecimal> sectionPriceMap = pricingList.stream()
                .collect(Collectors.toMap(ShowSectionPrice::getSectionId, ShowSectionPrice::getPrice));
        inventoryStatusHelper.ensureAllEligibleSectionsPriced(showId, show.getAuditoriumId(), sectionPriceMap);

        BigDecimal totalAmount = BigDecimal.ZERO;
        for (ShowInventory inv : inventoryRows) {
            SeatResponse seat = seatService.getSeat(inv.getSeatId());
            if (seat.getSeatStatus() != com.cineswift.theatre.api.model.SeatStatus.ACTIVE) {
                cineSwiftMetrics.recordBookingConflict();
                throw new ConflictException("Seat " + inv.getSeatId() + " is " + seat.getSeatStatus() + " and cannot be booked");
            }
            SectionResponse section = sectionService.getSection(seat.getSectionId());
            if (section.getSectionStatus() != com.cineswift.theatre.api.model.SectionStatus.ACTIVE) {
                cineSwiftMetrics.recordBookingConflict();
                throw new ConflictException("Section " + seat.getSectionId() + " is " + section.getSectionStatus() + " and cannot be booked");
            }
            BigDecimal price = sectionPriceMap.get(seat.getSectionId());
            if (price == null) {
                throw new ShowPricingMissingException("Pricing not configured for section " + seat.getSectionId() + " in show " + showId);
            }
            totalAmount = totalAmount.add(price);
        }

        // 6. Transition show_inventory status to BOOKED
        for (ShowInventory row : inventoryRows) {
            row.setStatus(ShowInventoryStatus.BOOKED);
            row.setHoldId(null);
            row.setHeldByUserId(null);
            row.setHoldExpiresAt(null);
        }
        showInventoryRepository.saveAll(inventoryRows);

        // 7. Persist Booking & Seats in PostgreSQL
        String bookingReference = "BKG-" + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        int paymentDeadlineSeconds = reservationSettingsService != null
                ? reservationSettingsService.getPaymentDeadlineSeconds()
                : 600;
        Instant paymentDeadline = now.plusSeconds(paymentDeadlineSeconds);
        Booking booking = Booking.builder()
                .bookingReference(bookingReference)
                .holdId(holdId)
                .userId(authenticatedUserId)
                .showId(showId)
                .bookingStatus(BookingStatus.PENDING_PAYMENT)
                .paymentDeadline(paymentDeadline)
                .totalAmount(totalAmount)
                .bookingTime(now)
                .build();
        booking = bookingRepository.save(booking);

        List<BookingSeat> savedSeats = new ArrayList<>(inventoryRows.size());
        for (ShowInventory inv : inventoryRows) {
            SeatResponse seat = seatService.getSeat(inv.getSeatId());
            BigDecimal price = sectionPriceMap.get(seat.getSectionId());
            BookingSeat bookingSeat = BookingSeat.builder()
                    .bookingId(booking.getBookingId())
                    .showId(showId)
                    .seatId(inv.getSeatId())
                    .sectionId(seat.getSectionId())
                    .price(price)
                    .seatStatus(BookingSeatStatus.BOOKED)
                    .showInventoryId(inv.getShowInventoryId())
                    .build();
            savedSeats.add(bookingSeatRepository.save(bookingSeat));
        }

        // 8. Register post-commit cache eviction and metrics
        cineSwiftMetrics.recordBookingCreatedCommitted();
        if (inventoryStatusHelper != null) {
            inventoryStatusHelper.registerAfterCommitCacheEviction(showId);
        } else if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    inventoryCacheEvictor.evict(showId);
                }
            });
        }

        log.info("Persisted pending booking {} (reference: {}) for user {} with {} seats, deadline: {}",
                booking.getBookingId(), bookingReference, authenticatedUserId, savedSeats.size(), paymentDeadline);
        return toResponse(booking, savedSeats);
    }

    @Override
    @Transactional
    public BookingResponse cancelBooking(Long bookingId, CancelBookingRequest request, Long authenticatedUserId, boolean isAdmin) {
        if (bookingId == null || authenticatedUserId == null) {
            throw new IllegalArgumentException("Booking ID and User ID must not be null");
        }

        if (request == null || request.getCancellationReason() == null) {
            throw new IllegalArgumentException("Cancellation reason must not be blank");
        }
        String rawReason = request.getCancellationReason();
        if (rawReason.trim().isEmpty()) {
            throw new IllegalArgumentException("Cancellation reason must not be blank");
        }
        if (rawReason.length() > 100) {
            throw new IllegalArgumentException("Cancellation reason must not exceed 100 characters");
        }
        String trimmedReason = rawReason.trim();

        // Strict lock hierarchy:
        // 1. Non-locking lookup to determine showId
        Long showId = bookingRepository.findShowIdByBookingId(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));

        // 2. Lock Show FOR SHARE
        ShowResponse show = showService.lockShowForBooking(showId);

        // 3. Lock Booking FOR UPDATE
        Booking booking = bookingRepository.findByIdForUpdate(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));

        if (!isAdmin && !booking.getUserId().equals(authenticatedUserId)) {
            throw new HoldAccessDeniedException("Booking does not belong to authenticated user");
        }

        // Customer Cancellation Cutoff
        if (!isAdmin) {
            if (show.getShowStatus() == ShowStatus.COMPLETED) {
                throw new ConflictException("Cannot cancel booking for a completed show");
            }
            LocalDateTime currentDateTime = LocalDateTime.now(effectiveClock());
            LocalDateTime showStartDateTime = LocalDateTime.of(show.getShowDate(), show.getShowStartTime());
            if (!currentDateTime.isBefore(showStartDateTime)) {
                throw new ConflictException(String.format(
                        "Customer cancellation is not permitted once the show has started (start time: %s, current time: %s)",
                        showStartDateTime, currentDateTime));
            }
        }

        BookingStatus previousStatus = booking.getBookingStatus();
        if (previousStatus == BookingStatus.CANCELLED) {
            cineSwiftMetrics.recordBookingConflict();
            throw new ConflictException("Booking is already cancelled");
        }

        booking.setBookingStatus(BookingStatus.CANCELLED);
        booking.setCancellationReason(trimmedReason);
        Booking savedBooking = bookingRepository.save(booking);
        cineSwiftMetrics.recordBookingStatusTransitionCommitted(previousStatus.name(), "CANCELLED");

        // 4. Decoupled SPI invocation (Payment handler @Order(1) locks payments in ascending payment_id order, Ticket handler @Order(2))
        // Must execute before BookingSeat and ShowInventory row locks to strictly preserve global lock hierarchy
        if (cancellationHandlers != null) {
            for (BookingCancellationHandler handler : cancellationHandlers) {
                handler.onBookingCancelled(bookingId);
            }
        }

        // 5. Lock BookingSeats in ascending seat_id order FOR UPDATE
        List<BookingSeat> seats = bookingSeatRepository.findByBookingIdOrderBySeatIdAscForUpdate(bookingId);
        List<Long> seatIds = seats.stream().map(BookingSeat::getSeatId).sorted().toList();

        // 6. Lock ShowInventory in ascending seat_id order FOR UPDATE
        List<ShowInventory> invRows = showInventoryRepository.findByShowIdAndSeatIdInForUpdate(savedBooking.getShowId(), seatIds);
        List<ShowInventory> ownedBookedRows = new ArrayList<>();
        for (BookingSeat seat : seats) {
            ShowInventory matchingInv = invRows.stream()
                    .filter(i -> i.getSeatId().equals(seat.getSeatId()))
                    .findFirst()
                    .orElse(null);
            if (matchingInv != null && matchingInv.getShowInventoryId().equals(seat.getShowInventoryId())
                    && matchingInv.getStatus() == ShowInventoryStatus.BOOKED) {
                ownedBookedRows.add(matchingInv);
            }
        }
        inventoryStatusHelper.releaseInventoryRowsRespectingParentStatus(savedBooking.getShowId(), ownedBookedRows);
        showInventoryRepository.saveAll(ownedBookedRows);

        for (BookingSeat s : seats) {
            s.setSeatStatus(BookingSeatStatus.CANCELLED);
            bookingSeatRepository.save(s);
        }

        if (inventoryStatusHelper != null) {
            inventoryStatusHelper.registerAfterCommitCacheEviction(showId);
        } else if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    inventoryCacheEvictor.evict(showId);
                }
            });
        }

        if (isAdmin && notificationService != null) {
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        try {
                            notificationService.sendAdminBookingCancellationNotification(bookingId, trimmedReason);
                        } catch (Exception e) {
                            log.error("Failed to emit admin booking cancellation notification for booking {}: {}", bookingId, e.getMessage());
                        }
                    }
                });
            } else {
                notificationService.sendAdminBookingCancellationNotification(bookingId, trimmedReason);
            }
        }

        log.info("Cancelled booking {} by user {}", bookingId, authenticatedUserId);
        return toResponse(savedBooking, seats);
    }

    @Override
    @Transactional(readOnly = true)
    public BookingResponse getBooking(Long bookingId, Long authenticatedUserId, boolean isAdmin) {
        if (bookingId == null || authenticatedUserId == null) {
            throw new IllegalArgumentException("Booking ID and User ID must not be null");
        }

        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));

        if (!isAdmin && !booking.getUserId().equals(authenticatedUserId)) {
            throw new HoldAccessDeniedException("Booking does not belong to authenticated user");
        }

        List<BookingSeat> seats = bookingSeatRepository.findByBookingId(bookingId);
        return toResponse(booking, seats);
    }

    @Override
    @Transactional(readOnly = true)
    public List<BookingResponse> getUserBookings(Long authenticatedUserId) {
        return getUserBookings(authenticatedUserId, null, null);
    }

    @Override
    @Transactional(readOnly = true)
    public List<BookingResponse> getUserBookings(Long authenticatedUserId, BookingStatus status, String timeline) {
        if (authenticatedUserId == null) {
            throw new IllegalArgumentException("User ID must not be null");
        }

        List<Booking> bookings = bookingRepository.findByUserIdOrderByBookingTimeDesc(authenticatedUserId);
        List<BookingResponse> responses = new ArrayList<>(bookings.size());
        java.time.LocalDateTime currentDateTime = java.time.LocalDateTime.now(effectiveClock());

        for (Booking b : bookings) {
            if (status != null && b.getBookingStatus() != status) {
                continue;
            }
            List<BookingSeat> seats = bookingSeatRepository.findByBookingId(b.getBookingId());
            BookingResponse resp = toResponse(b, seats);

            if (timeline != null && !timeline.trim().isEmpty()) {
                ShowResponse show = b.getShowId() != null
                        ? showService.findHistoricalShowById(b.getShowId()).orElse(null)
                        : null;
                if (show != null) {
                    java.time.LocalDateTime showStart = java.time.LocalDateTime.of(show.getShowDate(), show.getShowStartTime());
                    boolean isUpcoming = showStart.isAfter(currentDateTime) && show.getShowStatus() != ShowStatus.COMPLETED;
                    if ("UPCOMING".equalsIgnoreCase(timeline.trim()) && !isUpcoming) {
                        continue;
                    }
                    if ("PAST".equalsIgnoreCase(timeline.trim()) && isUpcoming) {
                        continue;
                    }
                }
            }

            responses.add(resp);
        }
        return responses;
    }

    @Override
    @Transactional(readOnly = true)
    public com.cineswift.common.dto.PageResponse<BookingResponse> getUserBookingsPaged(
            Long authenticatedUserId, int page, int size, BookingStatus status, String timeline) {
        if (page < 0) {
            throw new IllegalArgumentException("Page index must not be negative");
        }
        if (size < 1 || size > 100) {
            throw new IllegalArgumentException("Page size must be between 1 and 100");
        }

        List<BookingResponse> allMatching = getUserBookings(authenticatedUserId, status, timeline);
        int totalElements = allMatching.size();
        int totalPages = size > 0 ? (int) Math.ceil((double) totalElements / size) : 0;

        int fromIndex = Math.min(page * size, totalElements);
        int toIndex = Math.min(fromIndex + size, totalElements);
        List<BookingResponse> pageContent = allMatching.subList(fromIndex, toIndex);

        return com.cineswift.common.dto.PageResponse.<BookingResponse>builder()
                .content(pageContent)
                .page(page)
                .size(size)
                .totalElements(totalElements)
                .totalPages(totalPages)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<BookingResponse> searchAdminBookings(
            String bookingReference,
            Long userId,
            Long showId,
            Long theatreId,
            BookingStatus status,
            LocalDate fromDate,
            LocalDate toDate,
            int page,
            int size) {
        if (page < 0) {
            throw new IllegalArgumentException("Page index must not be negative");
        }
        if (size < 1 || size > 100) {
            throw new IllegalArgumentException("Page size must be between 1 and 100");
        }
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new IllegalArgumentException("fromDate cannot be after toDate");
        }

        Sort sort = Sort.by(Sort.Direction.DESC, "bookingTime").and(Sort.by(Sort.Direction.DESC, "bookingId"));
        PageRequest pageRequest = PageRequest.of(page, size, sort);

        Specification<Booking> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (bookingReference != null && !bookingReference.trim().isEmpty()) {
                predicates.add(cb.equal(cb.lower(root.get("bookingReference")), bookingReference.trim().toLowerCase()));
            }
            if (userId != null) {
                predicates.add(cb.equal(root.get("userId"), userId));
            }
            if (showId != null) {
                predicates.add(cb.equal(root.get("showId"), showId));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("bookingStatus"), status));
            }
            if (theatreId != null || fromDate != null || toDate != null) {
                Subquery<Long> showSubquery = query.subquery(Long.class);
                Root<com.cineswift.show.internal.model.Show> showRoot = showSubquery.from(com.cineswift.show.internal.model.Show.class);
                List<Predicate> subqueryPreds = new ArrayList<>();
                subqueryPreds.add(cb.equal(showRoot.get("showId"), root.get("showId")));
                if (fromDate != null) {
                    subqueryPreds.add(cb.greaterThanOrEqualTo(showRoot.get("showDate"), fromDate));
                }
                if (toDate != null) {
                    subqueryPreds.add(cb.lessThanOrEqualTo(showRoot.get("showDate"), toDate));
                }
                if (theatreId != null) {
                    Root<com.cineswift.theatre.internal.model.Auditorium> audiRoot = showSubquery.from(com.cineswift.theatre.internal.model.Auditorium.class);
                    subqueryPreds.add(cb.equal(showRoot.get("auditoriumId"), audiRoot.get("auditoriumId")));
                    subqueryPreds.add(cb.equal(audiRoot.get("theatre").get("theatreId"), theatreId));
                }
                showSubquery.select(cb.literal(1L)).where(subqueryPreds.toArray(new Predicate[0]));
                predicates.add(cb.exists(showSubquery));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<Booking> bookingPage = bookingRepository.findAll(spec, pageRequest);
        List<BookingResponse> content = bookingPage.getContent().stream()
                .map(b -> toResponse(b, bookingSeatRepository.findByBookingId(b.getBookingId())))
                .toList();

        return PageResponse.<BookingResponse>builder()
                .content(content)
                .page(bookingPage.getNumber())
                .size(bookingPage.getSize())
                .totalElements(bookingPage.getTotalElements())
                .totalPages(bookingPage.getTotalPages())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public BookingResponse getBookingById(Long bookingId) {
        if (bookingId == null) {
            throw new IllegalArgumentException("Booking ID must not be null");
        }

        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));

        List<BookingSeat> seats = bookingSeatRepository.findByBookingId(bookingId);
        return toResponse(booking, seats);
    }

    @Override
    @Transactional
    public BookingResponse confirmBooking(Long bookingId) {
        if (bookingId == null) {
            throw new IllegalArgumentException("Booking ID must not be null");
        }

        // Standardized lock order: 1. Lock Booking FOR UPDATE
        Booking booking = bookingRepository.findByIdForUpdate(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));
        refreshIfPresent(booking);

        if (booking.getBookingStatus() == BookingStatus.CONFIRMED) {
            List<BookingSeat> seats = bookingSeatRepository.findByBookingId(bookingId);
            return toResponse(booking, seats);
        }

        if (booking.getBookingStatus() != BookingStatus.PENDING_PAYMENT) {
            throw new ConflictException("Booking cannot be confirmed from status: " + booking.getBookingStatus());
        }

        Instant now = Instant.now(effectiveClock());
        if (booking.getPaymentDeadline() == null || !booking.getPaymentDeadline().isAfter(now)) {
            throw new ConflictException("Payment deadline has expired for booking: " + bookingId);
        }

        booking.setBookingStatus(BookingStatus.CONFIRMED);
        Booking savedBooking = bookingRepository.save(booking);
        cineSwiftMetrics.recordBookingStatusTransitionCommitted("PENDING_PAYMENT", "CONFIRMED");

        if (inventoryStatusHelper != null) {
            inventoryStatusHelper.registerAfterCommitCacheEviction(savedBooking.getShowId());
        } else if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    inventoryCacheEvictor.evict(savedBooking.getShowId());
                }
            });
        }

        List<BookingSeat> seats = bookingSeatRepository.findByBookingId(bookingId);
        log.info("Confirmed booking {} for user {}", bookingId, savedBooking.getUserId());
        return toResponse(savedBooking, seats);
    }

    @Override
    @Transactional
    public BookingResponse lockBookingForUpdate(Long bookingId) {
        if (bookingId == null) {
            throw new IllegalArgumentException("Booking ID must not be null");
        }
        Booking booking = bookingRepository.findByIdForUpdate(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));
        refreshIfPresent(booking);
        List<BookingSeat> seats = bookingSeatRepository.findByBookingId(bookingId);
        return toResponse(booking, seats);
    }

    @Override
    @Transactional(readOnly = true)
    public Long getBookingShowId(Long bookingId) {
        if (bookingId == null) {
            throw new IllegalArgumentException("Booking ID must not be null");
        }
        return bookingRepository.findShowIdByBookingId(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));
    }

    @Override
    @Transactional
    public BookingResponse cancelExpiredBooking(Long bookingId) {
        if (bookingId == null) {
            throw new IllegalArgumentException("Booking ID must not be null");
        }

        // Standardized lock order:
        // 1. Lock Booking FOR UPDATE
        Booking booking = bookingRepository.findByIdForUpdate(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));
        refreshIfPresent(booking);

        if (booking.getBookingStatus() != BookingStatus.PENDING_PAYMENT) {
            List<BookingSeat> seats = bookingSeatRepository.findByBookingId(bookingId);
            return toResponse(booking, seats);
        }

        booking.setBookingStatus(BookingStatus.CANCELLED);
        booking.setCancellationReason("Payment deadline expired");
        Booking savedBooking = bookingRepository.save(booking);
        cineSwiftMetrics.recordBookingStatusTransitionCommitted("PENDING_PAYMENT", "CANCELLED");

        // 2. Decoupled SPI invocation (Payment handler @Order(1) locks payments in ascending payment_id order, Ticket handler @Order(2))
        // Executed before BookingSeat and ShowInventory row locks to strictly preserve global lock hierarchy
        if (cancellationHandlers != null) {
            for (BookingCancellationHandler handler : cancellationHandlers) {
                handler.onBookingCancelled(bookingId);
            }
        }

        // 3. Lock BookingSeats in ascending seat_id order FOR UPDATE
        List<BookingSeat> seats = bookingSeatRepository.findByBookingIdOrderBySeatIdAscForUpdate(bookingId);
        List<Long> seatIds = seats.stream().map(BookingSeat::getSeatId).sorted().toList();

        // 4. Lock ShowInventory in ascending seat_id order FOR UPDATE
        List<ShowInventory> invRows = showInventoryRepository.findByShowIdAndSeatIdInForUpdate(savedBooking.getShowId(), seatIds);

        // Reclaim with verified inventory ownership and restore AVAILABLE vs INACTIVE respecting parent status
        List<ShowInventory> ownedBookedRows = new ArrayList<>();
        for (BookingSeat seat : seats) {
            ShowInventory matchingInv = invRows.stream()
                    .filter(i -> i.getSeatId().equals(seat.getSeatId()))
                    .findFirst()
                    .orElse(null);
            if (matchingInv != null && matchingInv.getShowInventoryId().equals(seat.getShowInventoryId())
                    && matchingInv.getStatus() == ShowInventoryStatus.BOOKED) {
                ownedBookedRows.add(matchingInv);
            }
        }
        inventoryStatusHelper.releaseInventoryRowsRespectingParentStatus(savedBooking.getShowId(), ownedBookedRows);
        showInventoryRepository.saveAll(ownedBookedRows);

        for (BookingSeat s : seats) {
            s.setSeatStatus(BookingSeatStatus.CANCELLED);
            bookingSeatRepository.save(s);
        }

        inventoryStatusHelper.registerAfterCommitCacheEviction(savedBooking.getShowId());

        if (notificationService != null) {
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        try {
                            notificationService.sendBookingPaymentDeadlineExpiredNotification(bookingId);
                        } catch (Exception e) {
                            log.error("Failed to emit booking deadline expiration notification for booking {}: {}", bookingId, e.getMessage());
                        }
                    }
                });
            } else {
                notificationService.sendBookingPaymentDeadlineExpiredNotification(bookingId);
            }
        }

        log.info("Expired and cancelled pending booking {} for user {}", bookingId, savedBooking.getUserId());
        return toResponse(savedBooking, seats);
    }

    @Override
    @Transactional
    public List<Long> getExpiredPendingBookingIds(Instant now, int limit) {
        if (now == null) {
            now = Instant.now(effectiveClock());
        }
        if (limit <= 0) {
            limit = 50;
        }
        return bookingRepository.findExpiredPendingBookingIdsForUpdate(now, limit);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasCustomerActivityForSchedule(Long scheduleId) {
        if (scheduleId == null) {
            return false;
        }
        return bookingRepository.existsCustomerActivityForSchedule(scheduleId, Instant.now(effectiveClock()));
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasCustomerActivityForShow(Long showId) {
        if (showId == null) {
            return false;
        }
        return bookingRepository.existsByShowId(showId)
                || showInventoryRepository.existsActiveHoldsForShow(showId, Instant.now(effectiveClock()));
    }

    @Override
    @Transactional(readOnly = true)
    public List<BookingResponse> getConfirmedBookingsForSchedule(Long scheduleId) {
        if (scheduleId == null) {
            return List.of();
        }
        return bookingRepository.findConfirmedBookingsByScheduleIdOrderByBookingIdAsc(scheduleId).stream()
                .map(b -> toResponse(b, bookingSeatRepository.findByBookingId(b.getBookingId())))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<BookingResponse> getBookingsByShowId(Long showId) {
        if (showId == null) {
            return List.of();
        }
        return bookingRepository.findByShowId(showId).stream()
                .map(b -> toResponse(b, bookingSeatRepository.findByBookingId(b.getBookingId())))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasBlockingBookingsForMovie(Long movieId) {
        if (movieId == null) {
            return false;
        }
        return bookingRepository.existsBlockingBookingsForMovie(movieId);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasBlockingBookingsForMovieRelease(Long movieId, Long movieReleaseId) {
        if (movieId == null || movieReleaseId == null) {
            return false;
        }
        return bookingRepository.existsBlockingBookingsForMovieRelease(movieId, movieReleaseId);
    }

    private void reclaimExpiredHoldGroup(String holdId) {
        List<ShowInventory> holdRows = showInventoryRepository.findByHoldIdForUpdate(holdId);
        List<ShowInventory> heldRows = holdRows.stream()
                .filter(r -> r.getStatus() == ShowInventoryStatus.HELD)
                .toList();
        if (!heldRows.isEmpty()) {
            Long holdShowId = heldRows.getFirst().getShowId();
            inventoryStatusHelper.releaseInventoryRowsRespectingParentStatus(holdShowId, heldRows);
            showInventoryRepository.saveAll(heldRows);
        }
        log.info("Reclaimed {} expired inventory rows for hold {}", holdRows.size(), holdId);
    }

    private BookingResponse toResponse(Booking booking, List<BookingSeat> seats) {
        List<BookingSeatResponse> seatResponses = seats.stream()
                .map(s -> {
                    String rowName = null;
                    Integer seatPosition = null;
                    String sectionName = null;
                    String seatLabel = null;
                    try {
                        if (seatService != null && s.getSeatId() != null) {
                            SeatResponse seat = seatService.getSeat(s.getSeatId());
                            if (seat != null) {
                                rowName = seat.getRowName();
                                seatPosition = seat.getSeatPosition();
                            }
                        }
                        if (sectionService != null && s.getSectionId() != null) {
                            SectionResponse sec = sectionService.getSection(s.getSectionId());
                            if (sec != null) {
                                sectionName = sec.getSectionName();
                            }
                        }
                    } catch (Exception ignored) {
                    }
                    if (rowName != null && seatPosition != null) {
                        seatLabel = (sectionName != null ? sectionName + " - " : "") + rowName + seatPosition;
                    } else {
                        seatLabel = "Seat " + s.getSeatId();
                    }
                    return BookingSeatResponse.builder()
                            .bookingSeatId(s.getBookingSeatId())
                            .seatId(s.getSeatId())
                            .sectionId(s.getSectionId())
                            .price(s.getPrice())
                            .seatStatus(s.getSeatStatus())
                            .rowName(rowName)
                            .seatPosition(seatPosition)
                            .sectionName(sectionName)
                            .seatLabel(seatLabel)
                            .build();
                })
                .toList();

        ShowResponse show = booking.getShowId() != null
                ? showService.findHistoricalShowById(booking.getShowId()).orElse(null)
                : null;

        ShowStatus showStatus = show != null ? show.getShowStatus() : null;
        String effectiveCancellationReason;
        if (showStatus == ShowStatus.CANCELLED && show != null && show.getCancellationReason() != null) {
            effectiveCancellationReason = show.getCancellationReason();
        } else {
            effectiveCancellationReason = booking.getCancellationReason();
        }

        BookingPaymentStatusProvider.PaymentStatusSummary paymentSummary =
                paymentStatusProvider.getPaymentStatusSummary(booking.getBookingId());

        boolean canCancel = false;
        if (booking.getBookingStatus() == BookingStatus.CONFIRMED && show != null && showStatus == ShowStatus.SCHEDULED) {
            java.time.LocalDateTime currentDateTime = java.time.LocalDateTime.now(effectiveClock());
            java.time.LocalDateTime showStartDateTime = java.time.LocalDateTime.of(show.getShowDate(), show.getShowStartTime());
            canCancel = currentDateTime.isBefore(showStartDateTime);
        }

        return BookingResponse.builder()
                .bookingId(booking.getBookingId())
                .bookingReference(booking.getBookingReference())
                .holdId(booking.getHoldId())
                .userId(booking.getUserId())
                .showId(booking.getShowId())
                .bookingStatus(booking.getBookingStatus())
                .paymentDeadline(booking.getPaymentDeadline())
                .cancellationReason(effectiveCancellationReason)
                .totalAmount(booking.getTotalAmount())
                .bookingTime(booking.getBookingTime())
                .seats(seatResponses)
                .showStatus(showStatus)
                .paymentStatus(paymentSummary != null ? paymentSummary.paymentStatus() : null)
                .refundStatus(paymentSummary != null ? paymentSummary.refundStatus() : null)
                .canCancel(canCancel)
                .build();
    }

    private Clock effectiveClock() {
        return clock != null ? clock : Clock.system(ZoneId.of("Asia/Kolkata"));
    }
}
