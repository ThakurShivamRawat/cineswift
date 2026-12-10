package com.cineswift.payment.internal.service;

import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.payment.api.model.PaymentStatus;
import com.cineswift.payment.internal.entity.Payment;
import com.cineswift.payment.internal.repository.PaymentRepository;
import com.cineswift.show.api.service.ShowService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

@Service
@Slf4j
public class PaymentExpirationWorker {

    private final BookingService bookingService;
    private final ShowService showService;
    private final PaymentRepository paymentRepository;
    private final Clock clock;

    public PaymentExpirationWorker(
            BookingService bookingService,
            ShowService showService,
            PaymentRepository paymentRepository) {
        this(bookingService, showService, paymentRepository, Clock.system(ZoneId.of("Asia/Kolkata")));
    }

    @Autowired
    public PaymentExpirationWorker(
            BookingService bookingService,
            ShowService showService,
            PaymentRepository paymentRepository,
            Clock clock) {
        this.bookingService = bookingService;
        this.showService = showService;
        this.paymentRepository = paymentRepository;
        this.clock = clock;
    }

    private Clock effectiveClock() {
        return clock != null ? clock : Clock.system(ZoneId.of("Asia/Kolkata"));
    }

    /**
     * Executes single booking expiration in an isolated transaction.
     * Strictly adheres to the global locking hierarchy:
     * Show (FOR SHARE) -> Booking (FOR UPDATE) -> Payments (payment_id ASC FOR UPDATE) -> BookingSeats (seat_id ASC FOR UPDATE) -> ShowInventory (seat_id ASC FOR UPDATE)
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public ExpirationResult expireSingleBooking(Long bookingId) {
        if (bookingId == null) {
            return ExpirationResult.SKIPPED;
        }

        // 1. Non-locking lookup to determine showId without polluting persistence context
        Long showId = bookingService.getBookingShowId(bookingId);

        // 2. Lock Show FOR SHARE
        showService.lockShowForBooking(showId);

        // 3. Lock Booking FOR UPDATE
        BookingResponse lockedBooking = bookingService.lockBookingForUpdate(bookingId);

        // Recheck state under lock: must be PENDING_PAYMENT with passed deadline
        if (lockedBooking.getBookingStatus() != BookingStatus.PENDING_PAYMENT) {
            log.info("Booking {} status is {} (not PENDING_PAYMENT); skipping expiration",
                    bookingId, lockedBooking.getBookingStatus());
            return ExpirationResult.SKIPPED;
        }

        Instant now = Instant.now(effectiveClock());
        if (lockedBooking.getPaymentDeadline() != null && lockedBooking.getPaymentDeadline().isAfter(now)) {
            log.info("Booking {} deadline {} has not passed (now: {}); skipping expiration",
                    bookingId, lockedBooking.getPaymentDeadline(), now);
            return ExpirationResult.SKIPPED;
        }

        // 4. Lock Payments in ascending payment_id order FOR UPDATE
        List<Payment> payments = paymentRepository.findByBookingIdOrderByPaymentIdAscForUpdate(bookingId);

        // Recheck: if a payment was already applied, do not expire!
        boolean hasAppliedPayment = payments.stream()
                .anyMatch(p -> p.getStatus() == PaymentStatus.SUCCEEDED && p.isAppliedToBooking());
        if (hasAppliedPayment) {
            log.warn("Booking {} has an applied successful payment; aborting expiration to prevent override", bookingId);
            return ExpirationResult.SKIPPED;
        }

        // Transition active attempts to EXPIRED
        for (Payment p : payments) {
            if (p.getStatus() == PaymentStatus.INITIATED || p.getStatus() == PaymentStatus.PENDING) {
                p.setStatus(PaymentStatus.EXPIRED);
                p.setFailureReason("Booking payment deadline expired");
                paymentRepository.save(p);
            }
        }

        // 5 & 6. Cancel booking, release seats and show_inventory in deterministic order with ownership check
        bookingService.cancelExpiredBooking(bookingId);

        log.info("Successfully expired and cancelled booking {} in isolated transaction", bookingId);
        return ExpirationResult.EXPIRED;
    }
}
