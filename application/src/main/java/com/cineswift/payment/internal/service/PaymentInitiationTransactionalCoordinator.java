package com.cineswift.payment.internal.service;

import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.booking.api.exception.HoldAccessDeniedException;
import com.cineswift.common.exception.ConflictException;
import com.cineswift.common.observability.CineSwiftMetrics;
import com.cineswift.payment.api.dto.InitiatePaymentRequest;
import com.cineswift.payment.api.model.PaymentStatus;
import com.cineswift.payment.api.model.RefundStatus;
import com.cineswift.payment.internal.entity.Payment;
import com.cineswift.payment.internal.repository.PaymentRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

@Service
@Slf4j
public class PaymentInitiationTransactionalCoordinator {

    private final PaymentRepository paymentRepository;
    private final BookingService bookingService;
    private final CineSwiftMetrics cineSwiftMetrics;
    private final Clock clock;

    public PaymentInitiationTransactionalCoordinator(
            PaymentRepository paymentRepository,
            BookingService bookingService,
            CineSwiftMetrics cineSwiftMetrics) {
        this(paymentRepository, bookingService, cineSwiftMetrics, Clock.system(ZoneId.of("Asia/Kolkata")));
    }

    @Autowired
    public PaymentInitiationTransactionalCoordinator(
            PaymentRepository paymentRepository,
            BookingService bookingService,
            CineSwiftMetrics cineSwiftMetrics,
            Clock clock) {
        this.paymentRepository = paymentRepository;
        this.bookingService = bookingService;
        this.cineSwiftMetrics = cineSwiftMetrics;
        this.clock = clock;
    }

    private Clock effectiveClock() {
        return clock != null ? clock : Clock.system(ZoneId.of("Asia/Kolkata"));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Payment createPaymentUnderLock(
            InitiatePaymentRequest request,
            Long authenticatedUserId,
            String idempotencyKey) {

        if (idempotencyKey == null || idempotencyKey.trim().isEmpty() || idempotencyKey.trim().length() > 64) {
            throw new IllegalArgumentException("Idempotency key must be nonblank and not exceed 64 characters");
        }
        idempotencyKey = idempotencyKey.trim();

        Long bookingId = request.getBookingId();

        // 1. PostgreSQL booking-row coordination: Acquire Booking FOR UPDATE to serialize competing initializations
        BookingResponse booking = bookingService.lockBookingForUpdate(bookingId);

        // Security check
        if (!booking.getUserId().equals(authenticatedUserId)) {
            throw new HoldAccessDeniedException("Booking does not belong to authenticated user");
        }

        // Recheck scoped idempotency under lock (in case concurrent request with same key committed)
        var existingPaymentOpt = paymentRepository.findByUserIdAndIdempotencyKey(authenticatedUserId, idempotencyKey);
        if (existingPaymentOpt.isPresent()) {
            Payment existing = existingPaymentOpt.get();
            if (!existing.getBookingId().equals(bookingId)) {
                cineSwiftMetrics.recordPaymentInitiation("conflict_key");
                throw new ConflictException("Idempotency key has already been used for a different booking");
            }
            return existing;
        }

        // 2. Active Attempt Guard under lock: at most one active (INITIATED, PENDING) attempt per booking
        boolean hasActiveAttempt = paymentRepository.existsByBookingIdAndStatusIn(
                bookingId, List.of(PaymentStatus.INITIATED, PaymentStatus.PENDING));
        if (hasActiveAttempt) {
            cineSwiftMetrics.recordPaymentInitiation("duplicate_active");
            throw new ConflictException("An active payment attempt already exists for booking " + bookingId);
        }

        // 3. Verify booking status and deadline
        if (booking.getBookingStatus() != BookingStatus.PENDING_PAYMENT) {
            throw new ConflictException("Booking is not in PENDING_PAYMENT status: " + booking.getBookingStatus());
        }

        Instant now = Instant.now(effectiveClock());
        if (booking.getPaymentDeadline() == null || !booking.getPaymentDeadline().isAfter(now)) {
            throw new ConflictException("Payment deadline has expired for booking: " + bookingId);
        }

        // 4. Create initial Payment record
        String gatewayRef = "MOCK-GW-INIT-" + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase();
        Payment payment = Payment.builder()
                .bookingId(bookingId)
                .userId(authenticatedUserId)
                .amount(booking.getTotalAmount())
                .currency("INR")
                .idempotencyKey(idempotencyKey)
                .status(PaymentStatus.PENDING)
                .refundStatus(RefundStatus.NONE)
                .appliedToBooking(false)
                .gatewayReference(gatewayRef)
                .build();

        Payment saved = paymentRepository.saveAndFlush(payment);
        cineSwiftMetrics.recordPaymentInitiationCommitted("success");
        log.info("Initiated payment {} for booking {} (user {})",
                saved.getPaymentId(), bookingId, authenticatedUserId);

        return saved;
    }
}
