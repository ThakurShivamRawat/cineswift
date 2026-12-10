package com.cineswift.payment.internal.service;

import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.exception.HoldAccessDeniedException;
import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.booking.internal.redis.InventoryCacheEvictor;
import com.cineswift.common.dto.PageResponse;
import com.cineswift.common.exception.ConflictException;
import com.cineswift.common.exception.ResourceNotFoundException;
import com.cineswift.notification.api.service.NotificationService;
import com.cineswift.payment.api.dto.AdminPaymentResponse;
import com.cineswift.payment.api.dto.InitiatePaymentRequest;
import com.cineswift.payment.api.dto.PaymentResponse;
import com.cineswift.payment.api.dto.SimulatePaymentRequest;
import com.cineswift.payment.api.gateway.PaymentGateway;
import com.cineswift.payment.api.model.PaymentOutcome;
import com.cineswift.payment.api.model.PaymentStatus;
import com.cineswift.payment.api.model.RefundStatus;
import com.cineswift.payment.api.service.PaymentService;
import com.cineswift.payment.internal.entity.Payment;
import com.cineswift.payment.internal.repository.PaymentRepository;
import com.cineswift.show.api.service.ShowService;
import com.cineswift.ticket.api.service.TicketService;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import org.springframework.dao.DataIntegrityViolationException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class PaymentServiceImpl implements PaymentService {

    private final PaymentRepository paymentRepository;
    private final BookingService bookingService;
    private final ShowService showService;
    private final PaymentGateway paymentGateway;
    private final TicketService ticketService;
    private final NotificationService notificationService;
    private final PaymentRefundWorker paymentRefundWorker;
    private final PaymentInitiationTransactionalCoordinator paymentInitiationTransactionalCoordinator;
    private final com.cineswift.common.observability.CineSwiftMetrics cineSwiftMetrics;
    private final InventoryCacheEvictor inventoryCacheEvictor;
    private final Clock clock;

    @Override
    public PaymentResponse initiatePayment(InitiatePaymentRequest request, Long authenticatedUserId, String idempotencyKeyHeader) {
        if (request == null || request.getBookingId() == null || authenticatedUserId == null) {
            throw new IllegalArgumentException("Booking ID and authenticated user ID must not be null");
        }

        String headerKey = (idempotencyKeyHeader != null) ? idempotencyKeyHeader.trim() : null;
        String bodyKey = (request.getIdempotencyKey() != null) ? request.getIdempotencyKey().trim() : null;

        if (headerKey != null && headerKey.isEmpty()) {
            headerKey = null;
        }
        if (bodyKey != null && bodyKey.isEmpty()) {
            bodyKey = null;
        }

        if (headerKey != null && bodyKey != null && !headerKey.equals(bodyKey)) {
            throw new IllegalArgumentException("Header Idempotency-Key and request body idempotencyKey do not match");
        }

        String idempotencyKey = headerKey != null ? headerKey : bodyKey;
        if (idempotencyKey == null || idempotencyKey.isEmpty()) {
            throw new IllegalArgumentException("Idempotency-Key is required either as an HTTP header or in the request body");
        }
        if (idempotencyKey.length() > 64) {
            throw new IllegalArgumentException("Idempotency key must not exceed 64 characters");
        }

        Long bookingId = request.getBookingId();

        // 1. Scoped Idempotency Check outside transaction: (user_id, idempotency_key)
        Optional<Payment> existingPaymentOpt = paymentRepository.findByUserIdAndIdempotencyKey(authenticatedUserId, idempotencyKey);
        if (existingPaymentOpt.isPresent()) {
            Payment existing = existingPaymentOpt.get();
            if (!existing.getBookingId().equals(bookingId)) {
                cineSwiftMetrics.recordPaymentInitiation("conflict_key");
                throw new ConflictException("Idempotency key has already been used for a different booking");
            }
            return toResponse(existing);
        }

        try {
            Payment payment = paymentInitiationTransactionalCoordinator.createPaymentUnderLock(request, authenticatedUserId, idempotencyKey);
            return toResponse(payment);
        } catch (DataIntegrityViolationException ex) {
            if (isIdempotencyConstraintViolation(ex)) {
                // Recovered outside the failed transaction boundary
                Optional<Payment> recovered = paymentRepository.findByUserIdAndIdempotencyKey(authenticatedUserId, idempotencyKey);
                if (recovered.isPresent()) {
                    Payment existing = recovered.get();
                    if (!existing.getBookingId().equals(bookingId)) {
                        cineSwiftMetrics.recordPaymentInitiation("conflict_key");
                        throw new ConflictException("Idempotency key has already been used for a different booking");
                    }
                    return toResponse(existing);
                }
            }
            throw ex; // Do not misclassify unrelated database constraint failures
        }
    }

    private boolean isIdempotencyConstraintViolation(DataIntegrityViolationException ex) {
        String msg = ex.getMessage();
        if (msg != null && msg.contains("uk_payments_user_idempotency")) {
            return true;
        }
        Throwable cause = ex.getCause();
        while (cause != null) {
            if (cause.getMessage() != null && cause.getMessage().contains("uk_payments_user_idempotency")) {
                return true;
            }
            cause = cause.getCause();
        }
        return false;
    }

    @Override
    @Transactional(readOnly = true)
    public PaymentResponse getPayment(Long paymentId, Long authenticatedUserId, boolean isAdmin) {
        if (paymentId == null || authenticatedUserId == null) {
            throw new IllegalArgumentException("Payment ID and User ID must not be null");
        }

        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found: " + paymentId));

        if (!isAdmin && !payment.getUserId().equals(authenticatedUserId)) {
            throw new HoldAccessDeniedException("Payment does not belong to authenticated user");
        }

        return toResponse(payment);
    }

    @Override
    @Transactional(readOnly = true)
    public PaymentResponse getPaymentById(Long paymentId) {
        if (paymentId == null) {
            throw new IllegalArgumentException("Payment ID must not be null");
        }

        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found: " + paymentId));

        return toResponse(payment);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PaymentResponse> getPaymentsForBooking(Long bookingId, Long authenticatedUserId, boolean isAdmin) {
        if (bookingId == null || authenticatedUserId == null) {
            throw new IllegalArgumentException("Booking ID and User ID must not be null");
        }

        BookingResponse booking = bookingService.getBookingById(bookingId);
        if (!isAdmin && !booking.getUserId().equals(authenticatedUserId)) {
            throw new HoldAccessDeniedException("Booking does not belong to authenticated user");
        }

        List<Payment> payments = paymentRepository.findByBookingIdOrderByPaymentIdAsc(bookingId);
        return payments.stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional
    public PaymentResponse simulatePaymentOutcome(Long paymentId, SimulatePaymentRequest request, Long authenticatedUserId) {
        return simulatePaymentOutcome(paymentId, request, authenticatedUserId, false);
    }

    @Override
    @Transactional
    public PaymentResponse simulatePaymentOutcome(Long paymentId, SimulatePaymentRequest request, Long authenticatedUserId, boolean isAdmin) {
        if (paymentId == null || request == null || request.getOutcome() == null || authenticatedUserId == null) {
            throw new IllegalArgumentException("Payment ID, Outcome, and User ID must not be null");
        }

        // Validate failure reason length and format
        String failureReason = null;
        if (request.getOutcome() == PaymentOutcome.FAILURE) {
            if (request.getReason() != null) {
                if (request.getReason().length() > 255) {
                    throw new IllegalArgumentException("Failure reason must not exceed 255 characters");
                }
                String trimmed = request.getReason().trim();
                failureReason = trimmed.isEmpty() ? "Payment rejected by bank" : trimmed;
            } else {
                failureReason = "Payment rejected by bank";
            }
        }

        // Standardized Lock Order:
        // 1. Non-locking lookup to determine bookingId
        Long bookingId = paymentRepository.findBookingIdByPaymentId(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found: " + paymentId));

        // 2. Non-locking lookup of showId
        BookingResponse rawBooking = bookingService.getBookingById(bookingId);
        Long showId = rawBooking.getShowId();

        // 3. Lock Show FOR SHARE
        showService.lockShowForBooking(showId);

        // 4. Lock Booking FOR UPDATE
        BookingResponse booking = bookingService.lockBookingForUpdate(bookingId);

        // Security check: only booking owner or admin can simulate payment
        if (!isAdmin && !booking.getUserId().equals(authenticatedUserId)) {
            throw new HoldAccessDeniedException("Payment does not belong to authenticated user");
        }

        // 5. Lock Payment FOR UPDATE
        Payment payment = paymentRepository.findByIdForUpdate(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found: " + paymentId));

        // 6. Check terminal status and idempotency
        if (payment.getStatus() == PaymentStatus.SUCCEEDED) {
            if (request.getOutcome() == PaymentOutcome.SUCCESS) {
                log.info("Payment {} already in SUCCEEDED status; returning existing response idempotently", paymentId);
                return toResponse(payment);
            }
            throw new ConflictException("Payment has already succeeded; conflicting terminal transition to " + request.getOutcome() + " is not permitted");
        }

        if (payment.getStatus() == PaymentStatus.FAILED) {
            if (request.getOutcome() == PaymentOutcome.FAILURE) {
                log.info("Payment {} already in FAILED status; returning existing response idempotently", paymentId);
                return toResponse(payment);
            }
            throw new ConflictException("Payment has already failed; conflicting terminal transition to " + request.getOutcome() + " is not permitted");
        }

        if (payment.getStatus() == PaymentStatus.EXPIRED) {
            if (request.getOutcome() == PaymentOutcome.EXPIRED) {
                log.info("Payment {} already in EXPIRED status; returning existing response idempotently", paymentId);
                return toResponse(payment);
            }
            if (request.getOutcome() != PaymentOutcome.SUCCESS) {
                throw new ConflictException("Payment has already expired; conflicting transition to " + request.getOutcome() + " is not permitted");
            }
            // request.getOutcome() == PaymentOutcome.SUCCESS -> special late-success exception allowed!
        }

        if (payment.getStatus() == PaymentStatus.PENDING && request.getOutcome() == PaymentOutcome.PENDING) {
            log.info("Payment {} remains PENDING; returning existing response idempotently", paymentId);
            return toResponse(payment);
        }

        // 7. Process outcome through gateway
        PaymentGateway.GatewayPaymentResult gwResult = paymentGateway.charge(
                payment.getGatewayReference(), payment.getAmount(), payment.getCurrency(), request.getOutcome());

        Instant now = Instant.now(effectiveClock());

        if (request.getOutcome() == PaymentOutcome.SUCCESS) {
            // Check if booking can be confirmed
            boolean isPending = booking.getBookingStatus() == BookingStatus.PENDING_PAYMENT;
            boolean notExpired = booking.getPaymentDeadline() != null && booking.getPaymentDeadline().isAfter(now);

            if (isPending && notExpired) {
                // Settle booking
                bookingService.confirmBooking(bookingId);

                payment.setStatus(PaymentStatus.SUCCEEDED);
                payment.setAppliedToBooking(true);
                payment.setRefundStatus(RefundStatus.NONE);
                payment.setGatewayReference(gwResult.gatewayReference());
                payment = paymentRepository.save(payment);

                // Issue persistent Ticket
                ticketService.issueTicket(bookingId);

                // Post-commit notification & inventory cache eviction
                if (TransactionSynchronizationManager.isSynchronizationActive()) {
                    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            try {
                                if (inventoryCacheEvictor != null) {
                                    inventoryCacheEvictor.evict(showId);
                                }
                            } catch (Exception e) {
                                log.warn("Failed to evict inventory cache on payment success for show {}: {}", showId, e.getMessage());
                            }
                            try {
                                notificationService.sendBookingConfirmation(bookingId);
                            } catch (Exception e) {
                                log.error("Failed to emit booking confirmation notification for booking {}: {}", bookingId, e.getMessage());
                            }
                        }
                    });
                } else {
                    if (inventoryCacheEvictor != null) {
                        inventoryCacheEvictor.evict(showId);
                    }
                    notificationService.sendBookingConfirmation(bookingId);
                }
                cineSwiftMetrics.recordPaymentOutcomeCommitted("SUCCESS");
                log.info("Payment {} SUCCEEDED and applied to booking {}", paymentId, bookingId);
            } else {
                // Late payment after cancellation/expiration: applied_to_booking = false, refund_status = REQUIRED
                payment.setStatus(PaymentStatus.SUCCEEDED);
                payment.setAppliedToBooking(false);
                payment.setRefundStatus(RefundStatus.REQUIRED);
                payment.setGatewayReference(gwResult.gatewayReference());
                payment.setFailureReason("Booking status was " + booking.getBookingStatus() + " at payment confirmation");
                payment = paymentRepository.save(payment);

                cineSwiftMetrics.recordPaymentOutcomeCommitted("SUCCESS");
                cineSwiftMetrics.recordPaymentRefundCommitted("late_payment", "required");
                log.warn("Late payment {} succeeded after booking {} expired/cancelled. Mock refund REQUIRED.", paymentId, bookingId);

                // Consolidated mock refund execution post-commit (counts as Attempt 1)
                final Long pid = payment.getPaymentId();
                if (TransactionSynchronizationManager.isSynchronizationActive()) {
                    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            try {
                                paymentRefundWorker.claimAndProcessRefund(pid);
                            } catch (Exception ex) {
                                log.error("Failed to process mock refund for late payment {}", pid, ex);
                            }
                        }
                    });
                } else {
                    paymentRefundWorker.claimAndProcessRefund(pid);
                }
            }
        } else if (request.getOutcome() == PaymentOutcome.FAILURE) {
            payment.setStatus(PaymentStatus.FAILED);
            payment.setAppliedToBooking(false);
            payment.setFailureReason(failureReason);
            payment.setGatewayReference(gwResult.gatewayReference());
            payment = paymentRepository.save(payment);
            cineSwiftMetrics.recordPaymentOutcomeCommitted("FAILURE");
            log.info("Payment {} FAILED for booking {}", paymentId, bookingId);

            final String finalFailureReason = failureReason;
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        try {
                            notificationService.sendPaymentFailureNotification(bookingId, finalFailureReason);
                        } catch (Exception e) {
                            log.error("Failed to emit payment failure notification for booking {}: {}", bookingId, e.getMessage());
                        }
                    }
                });
            } else {
                notificationService.sendPaymentFailureNotification(bookingId, finalFailureReason);
            }
        } else if (request.getOutcome() == PaymentOutcome.EXPIRED) {
            payment.setStatus(PaymentStatus.EXPIRED);
            payment.setAppliedToBooking(false);
            payment.setFailureReason("Payment expired by user or bank");
            payment.setGatewayReference(gwResult.gatewayReference());
            payment = paymentRepository.save(payment);
            cineSwiftMetrics.recordPaymentOutcomeCommitted("EXPIRED");
            log.info("Payment {} EXPIRED for booking {}", paymentId, bookingId);
        } else if (request.getOutcome() == PaymentOutcome.PENDING) {
            payment.setStatus(PaymentStatus.PENDING);
            payment.setGatewayReference(gwResult.gatewayReference());
            payment = paymentRepository.save(payment);
            cineSwiftMetrics.recordPaymentOutcomeCommitted("PENDING");
            log.info("Payment {} remains PENDING for booking {}", paymentId, bookingId);
        }

        return toResponse(payment);
    }

    @Override
    @Transactional
    public AdminPaymentResponse retryRefund(Long paymentId, Long adminUserId) {
        if (paymentId == null || adminUserId == null) {
            throw new IllegalArgumentException("Payment ID and Admin User ID must not be null");
        }

        // 1. Lock payment row FOR UPDATE
        Payment payment = paymentRepository.findByIdForUpdate(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found: " + paymentId));

        // 2. Concurrency & eligibility checks:
        if (payment.getRefundStatus() == RefundStatus.COMPLETED) {
            throw new ConflictException("Refund has already been completed for payment " + paymentId);
        }
        if (payment.getRefundStatus() != RefundStatus.FAILED) {
            throw new ConflictException("Payment is not in FAILED refund status: current status is " + payment.getRefundStatus());
        }
        if (payment.getStatus() != PaymentStatus.SUCCEEDED) {
            throw new ConflictException("Payment must be in SUCCEEDED status to refund");
        }

        // 3. Record attempt tracking
        int manualAttempts = payment.getManualRefundAttempts() + 1;
        payment.setManualRefundAttempts(manualAttempts);
        Instant now = Instant.now(effectiveClock());
        payment.setLastRefundAttemptAt(now);
        payment.setLastAdminRefundUserId(adminUserId);

        // 4. Execute single manual attempt via paymentGateway
        PaymentGateway.GatewayRefundResult refundResult;
        try {
            refundResult = paymentGateway.refund(
                    payment.getGatewayReference(), payment.getAmount(), payment.getCurrency());
        } catch (Exception ex) {
            log.error("Exception in manual admin refund attempt for payment {}", paymentId, ex);
            String errorMsg = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
            refundResult = new PaymentGateway.GatewayRefundResult(RefundStatus.FAILED, null, errorMsg);
        }

        if (refundResult != null && refundResult.status() == RefundStatus.COMPLETED) {
            payment.setRefundStatus(RefundStatus.COMPLETED);
            payment.setLastRefundFailureReason(null);
            payment = paymentRepository.save(payment);

            String amountStr = payment.getAmount().toPlainString();
            cineSwiftMetrics.recordPaymentRefundCommitted("admin_manual", "completed");

            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        try {
                            notificationService.sendRefundNotification(paymentId, amountStr);
                        } catch (Exception e) {
                            log.error("Failed to emit refund completion notification for payment {}: {}", paymentId, e.getMessage());
                        }
                    }
                });
            } else {
                notificationService.sendRefundNotification(paymentId, amountStr);
            }
            log.info("Admin {} successfully retried refund for payment {}: COMPLETED", adminUserId, paymentId);
        } else {
            payment.setRefundStatus(RefundStatus.FAILED);
            String lastFailureReason = (refundResult != null && refundResult.errorMessage() != null)
                    ? refundResult.errorMessage()
                    : "Admin manual refund attempt failed";
            if (lastFailureReason.length() > 255) {
                lastFailureReason = lastFailureReason.substring(0, 255);
            }
            payment.setLastRefundFailureReason(lastFailureReason);
            payment = paymentRepository.save(payment);
            cineSwiftMetrics.recordPaymentRefundCommitted("admin_manual", "failed");
            log.warn("Admin {} retried refund for payment {} failed: {}", adminUserId, paymentId, lastFailureReason);
        }

        return toAdminResponse(payment);
    }

    private PaymentResponse toResponse(Payment payment) {
        return PaymentResponse.builder()
                .paymentId(payment.getPaymentId())
                .bookingId(payment.getBookingId())
                .userId(payment.getUserId())
                .amount(payment.getAmount())
                .currency(payment.getCurrency())
                .idempotencyKey(payment.getIdempotencyKey())
                .status(payment.getStatus())
                .refundStatus(payment.getRefundStatus())
                .appliedToBooking(payment.isAppliedToBooking())
                .gatewayReference(payment.getGatewayReference())
                .failureReason(payment.getFailureReason())
                .createdAt(payment.getCreatedAt())
                .updatedAt(payment.getUpdatedAt())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<AdminPaymentResponse> searchAdminPayments(
            Long bookingId,
            Long userId,
            PaymentStatus status,
            RefundStatus refundStatus,
            boolean failedRefundsOnly,
            int page,
            int size) {
        if (page < 0) {
            throw new IllegalArgumentException("Page index must not be negative");
        }
        if (size < 1 || size > 100) {
            throw new IllegalArgumentException("Page size must be between 1 and 100");
        }

        Sort sort = Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by(Sort.Direction.DESC, "paymentId"));
        PageRequest pageRequest = PageRequest.of(page, size, sort);

        Specification<Payment> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (bookingId != null) {
                predicates.add(cb.equal(root.get("bookingId"), bookingId));
            }
            if (userId != null) {
                predicates.add(cb.equal(root.get("userId"), userId));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (refundStatus != null) {
                predicates.add(cb.equal(root.get("refundStatus"), refundStatus));
            } else if (failedRefundsOnly) {
                predicates.add(cb.equal(root.get("refundStatus"), RefundStatus.FAILED));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<Payment> paymentPage = paymentRepository.findAll(spec, pageRequest);
        List<AdminPaymentResponse> content = paymentPage.getContent().stream()
                .map(this::toAdminResponse)
                .toList();

        return PageResponse.<AdminPaymentResponse>builder()
                .content(content)
                .page(paymentPage.getNumber())
                .size(paymentPage.getSize())
                .totalElements(paymentPage.getTotalElements())
                .totalPages(paymentPage.getTotalPages())
                .build();
    }

    private AdminPaymentResponse toAdminResponse(Payment payment) {
        return AdminPaymentResponse.builder()
                .paymentId(payment.getPaymentId())
                .bookingId(payment.getBookingId())
                .userId(payment.getUserId())
                .amount(payment.getAmount())
                .currency(payment.getCurrency())
                .idempotencyKey(payment.getIdempotencyKey())
                .status(payment.getStatus())
                .refundStatus(payment.getRefundStatus())
                .appliedToBooking(payment.isAppliedToBooking())
                .gatewayReference(payment.getGatewayReference())
                .failureReason(payment.getFailureReason())
                .automaticRefundAttempts(payment.getAutomaticRefundAttempts())
                .manualRefundAttempts(payment.getManualRefundAttempts())
                .lastRefundAttemptAt(payment.getLastRefundAttemptAt())
                .lastRefundFailureReason(payment.getLastRefundFailureReason())
                .lastAdminRefundUserId(payment.getLastAdminRefundUserId())
                .createdAt(payment.getCreatedAt())
                .updatedAt(payment.getUpdatedAt())
                .build();
    }

    private Clock effectiveClock() {
        return clock != null ? clock : Clock.system(ZoneId.of("Asia/Kolkata"));
    }
}
