package com.cineswift.payment.internal.service;

import com.cineswift.notification.api.service.NotificationService;
import com.cineswift.payment.api.gateway.PaymentGateway;
import com.cineswift.payment.api.model.RefundStatus;
import com.cineswift.payment.internal.entity.Payment;
import com.cineswift.payment.internal.repository.PaymentRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

@Service
@Slf4j
public class PaymentRefundWorker {

    private final PaymentGateway paymentGateway;
    private final PaymentRepository paymentRepository;
    private final NotificationService notificationService;
    private final com.cineswift.common.observability.CineSwiftMetrics cineSwiftMetrics;
    private final Clock clock;

    public PaymentRefundWorker(
            PaymentGateway paymentGateway,
            PaymentRepository paymentRepository,
            NotificationService notificationService,
            com.cineswift.common.observability.CineSwiftMetrics cineSwiftMetrics) {
        this(paymentGateway, paymentRepository, notificationService, cineSwiftMetrics, Clock.system(ZoneId.of("Asia/Kolkata")));
    }

    @Autowired
    public PaymentRefundWorker(
            PaymentGateway paymentGateway,
            PaymentRepository paymentRepository,
            NotificationService notificationService,
            com.cineswift.common.observability.CineSwiftMetrics cineSwiftMetrics,
            Clock clock) {
        this.paymentGateway = paymentGateway;
        this.paymentRepository = paymentRepository;
        this.notificationService = notificationService;
        this.cineSwiftMetrics = cineSwiftMetrics;
        this.clock = clock;
    }

    private Clock effectiveClock() {
        return clock != null ? clock : Clock.system(ZoneId.of("Asia/Kolkata"));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public RefundProcessingResult claimAndProcessRefund(Long paymentId) {
        if (paymentId == null) {
            return RefundProcessingResult.SKIPPED;
        }

        Payment payment = paymentRepository.findByIdForUpdate(paymentId).orElse(null);
        if (payment == null) {
            log.warn("Payment {} not found for refund processing", paymentId);
            return RefundProcessingResult.SKIPPED;
        }

        // Recheck under row lock: only process if refundStatus is REQUIRED
        if (payment.getRefundStatus() != RefundStatus.REQUIRED) {
            log.debug("Payment {} refund status is already {}, skipping claim", paymentId, payment.getRefundStatus());
            return RefundProcessingResult.SKIPPED;
        }

        // Recheck attempt limit under lock
        if (payment.getAutomaticRefundAttempts() >= 3) {
            log.warn("Payment {} has already reached maximum automatic refund attempts ({}); marking FAILED",
                    paymentId, payment.getAutomaticRefundAttempts());
            payment.setRefundStatus(RefundStatus.FAILED);
            paymentRepository.save(payment);
            return RefundProcessingResult.FAILED;
        }

        // Increment automatic attempt count exactly once for this execution
        int currentAttempt = payment.getAutomaticRefundAttempts() + 1;
        payment.setAutomaticRefundAttempts(currentAttempt);
        payment.setLastRefundAttemptAt(Instant.now(effectiveClock()));

        PaymentGateway.GatewayRefundResult refundResult;
        try {
            refundResult = paymentGateway.refund(
                    payment.getGatewayReference(), payment.getAmount(), payment.getCurrency());
        } catch (Exception ex) {
            log.error("Exception invoking payment gateway refund for payment {}", paymentId, ex);
            String errorMsg = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
            refundResult = new PaymentGateway.GatewayRefundResult(RefundStatus.FAILED, null, errorMsg);
        }

        if (refundResult != null && refundResult.status() == RefundStatus.COMPLETED) {
            payment.setRefundStatus(RefundStatus.COMPLETED);
            payment.setLastRefundFailureReason(null);
            paymentRepository.save(payment);

            String amountStr = payment.getAmount().toPlainString();
            cineSwiftMetrics.recordPaymentRefundCommitted("recovery", "completed");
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

            log.info("Successfully processed consolidated refund for payment {} (attempt {}): status={}",
                    paymentId, currentAttempt, refundResult.status());
            return RefundProcessingResult.COMPLETED;
        }

        // Non-completion branch (gateway failure or exception):
        String failureReason = (refundResult != null && refundResult.errorMessage() != null)
                ? refundResult.errorMessage()
                : "Gateway refund did not complete";
        if (failureReason.length() > 255) {
            failureReason = failureReason.substring(0, 255);
        }
        payment.setLastRefundFailureReason(failureReason);

        if (currentAttempt >= 3) {
            payment.setRefundStatus(RefundStatus.FAILED);
            log.warn("Automatic refund attempt {}/3 failed for payment {}. Marking refundStatus=FAILED.", currentAttempt, paymentId);
        } else {
            payment.setRefundStatus(RefundStatus.REQUIRED);
            log.warn("Automatic refund attempt {}/3 failed for payment {}. Preserving refundStatus=REQUIRED for retry.", currentAttempt, paymentId);
        }
        paymentRepository.save(payment);
        cineSwiftMetrics.recordPaymentRefundCommitted("recovery", "failed");

        return RefundProcessingResult.FAILED;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void processRefund(Long paymentId, String gatewayReference, BigDecimal amount, String currency) {
        claimAndProcessRefund(paymentId);
    }
}
