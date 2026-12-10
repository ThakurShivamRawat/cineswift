package com.cineswift.payment.internal.service;

import com.cineswift.payment.internal.repository.PaymentRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Slf4j
public class PaymentRefundRecoveryWorker {

    private static final int BATCH_SIZE = 50;

    private final PaymentRepository paymentRepository;
    private final PaymentRefundWorker paymentRefundWorker;
    private final com.cineswift.common.observability.CineSwiftMetrics cineSwiftMetrics;

    public PaymentRefundRecoveryWorker(
            PaymentRepository paymentRepository,
            PaymentRefundWorker paymentRefundWorker,
            com.cineswift.common.observability.CineSwiftMetrics cineSwiftMetrics) {
        this.paymentRepository = paymentRepository;
        this.paymentRefundWorker = paymentRefundWorker;
        this.cineSwiftMetrics = cineSwiftMetrics;
    }

    @Transactional
    public List<Long> getEligibleRefundPaymentIds(int limit) {
        return paymentRepository.findEligibleRefundPaymentIdsForUpdateSkipLocked("REQUIRED", 3, limit);
    }

    @Scheduled(fixedDelay = 10000)
    public void recoverPendingRefunds() {
        String executionId = "job-refund-recovery-" + java.util.UUID.randomUUID();
        org.slf4j.MDC.put("executionId", executionId);
        long start = System.currentTimeMillis();

        try {
            List<Long> requiredRefundPaymentIds = getEligibleRefundPaymentIds(BATCH_SIZE);
            int candidates = requiredRefundPaymentIds.size();
            if (candidates == 0) {
                long durationMs = System.currentTimeMillis() - start;
                cineSwiftMetrics.recordRefundRecoveryJob("success", 0, 0, 0, 0, durationMs);
                return;
            }

            int completed = 0;
            int skipped = 0;
            int failed = 0;

            log.info("Found {} payments with refund_status = REQUIRED (<3 attempts) to recover", candidates);
            for (Long paymentId : requiredRefundPaymentIds) {
                try {
                    RefundProcessingResult result = paymentRefundWorker.claimAndProcessRefund(paymentId);
                    if (result == RefundProcessingResult.COMPLETED) {
                        completed++;
                    } else if (result == RefundProcessingResult.FAILED) {
                        failed++;
                    } else {
                        skipped++;
                    }
                } catch (Exception ex) {
                    failed++;
                    log.error("Error recovering refund for payment {}", paymentId, ex);
                }
            }

            long durationMs = System.currentTimeMillis() - start;
            String outcome;
            if (failed == 0) {
                outcome = "success";
            } else if (completed > 0) {
                outcome = "partial_failure";
            } else {
                outcome = "failure";
            }

            log.info("PaymentRefundRecoveryJob: candidates={} completed={} skipped={} failed={} durationMs={} result={}",
                    candidates, completed, skipped, failed, durationMs, outcome);
            cineSwiftMetrics.recordRefundRecoveryJob(outcome, candidates, completed, skipped, failed, durationMs);
        } catch (Exception e) {
            long durationMs = System.currentTimeMillis() - start;
            cineSwiftMetrics.recordRefundRecoveryJob("failure", 0, 0, durationMs);
            log.error("Failed during scheduled refund recovery run", e);
        } finally {
            org.slf4j.MDC.remove("executionId");
        }
    }
}
