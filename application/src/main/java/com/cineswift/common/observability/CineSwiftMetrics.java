package com.cineswift.common.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * Centralized, transaction-aware metrics service for CineSwift.
 *
 * <p>Separates operational attempts from committed business outcomes. All committed state transitions
 * (bookings, payments, cancellations, refunds, expirations) are recorded via {@link #recordAfterCommit(Runnable)}
 * ensuring that rolled-back transactions never increment success metrics.</p>
 *
 * <p>Callback execution inside {@link #recordAfterCommit(Runnable)} is strictly isolated with exception
 * handling so instrumentation errors cannot fail committed business transactions.</p>
 */
@Component
@Slf4j
public class CineSwiftMetrics {

    private final MeterRegistry meterRegistry;

    public CineSwiftMetrics(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    /**
     * Executes the given action only after the current transaction successfully commits.
     * If no transaction synchronization is active, executes immediately.
     * All exceptions thrown by the action are isolated and logged.
     */
    public void recordAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        try {
                            action.run();
                        } catch (RuntimeException ex) {
                            log.error("Failed to execute post-commit metric callback: {}", ex.getMessage(), ex);
                        }
                    }
                });
            } else {
                log.warn("Transaction is active but synchronization is unavailable; omitting early committed-success metric execution");
            }
        } else {
            try {
                action.run();
            } catch (RuntimeException ex) {
                log.error("Failed to execute metric callback: {}", ex.getMessage(), ex);
            }
        }
    }

    // ==========================================
    // 1. Redis Cache Metrics
    // ==========================================

    public void recordCacheRequest(String result) {
        meterRegistry.counter("cineswift.cache.inventory.requests", "result", result).increment();
    }

    public void recordCachePopulation(String result) {
        meterRegistry.counter("cineswift.cache.inventory.populations", "result", result).increment();
    }

    public void recordCacheEviction(String result) {
        meterRegistry.counter("cineswift.cache.inventory.evictions", "result", result).increment();
    }

    // ==========================================
    // 2. Redis Distributed Lock Metrics
    // ==========================================

    public void recordLockAcquisition(String lockType, String result) {
        meterRegistry.counter("cineswift.lock.acquisitions", "lock_type", lockType, "result", result).increment();
    }

    public void recordLockRelease(String lockType, String result) {
        meterRegistry.counter("cineswift.lock.releases", "lock_type", lockType, "result", result).increment();
    }

    public void recordLockWaitDuration(String lockType, Duration duration) {
        meterRegistry.timer("cineswift.lock.wait.duration", "lock_type", lockType)
                .record(duration.toMillis(), TimeUnit.MILLISECONDS);
    }

    // ==========================================
    // 3. Booking Metrics (Committed Outcomes)
    // ==========================================

    public void recordBookingCreatedCommitted() {
        recordAfterCommit(() -> meterRegistry.counter("cineswift.booking.reservations", "result", "created").increment());
    }

    public void recordBookingConflict() {
        meterRegistry.counter("cineswift.booking.reservations", "result", "conflict").increment();
    }

    public void recordBookingStatusTransitionCommitted(String fromStatus, String toStatus) {
        recordAfterCommit(() -> meterRegistry.counter("cineswift.booking.status.transitions", "from", fromStatus, "to", toStatus).increment());
    }

    // ==========================================
    // 4. Payment Metrics (Mock, Committed Outcomes)
    // ==========================================

    public void recordPaymentInitiation(String result) {
        meterRegistry.counter("cineswift.payment.initiations", "result", result).increment();
    }

    public void recordPaymentInitiationCommitted(String result) {
        recordAfterCommit(() -> meterRegistry.counter("cineswift.payment.initiations", "result", result).increment());
    }

    public void recordPaymentOutcomeCommitted(String outcome) {
        recordAfterCommit(() -> meterRegistry.counter("cineswift.payment.outcomes", "outcome", outcome).increment());
    }

    public void recordPaymentRefundCommitted(String type, String result) {
        recordAfterCommit(() -> meterRegistry.counter("cineswift.payment.refunds", "type", type, "result", result).increment());
    }

    // ==========================================
    // 5. Background Job Metrics
    // ==========================================

    public void recordExpirationJob(String result, int candidates, int expired, long durationMs) {
        recordExpirationJob(result, candidates, expired, 0, 0, durationMs);
    }

    public void recordExpirationJob(String result, int candidates, int expired, int skipped, int failed, long durationMs) {
        meterRegistry.counter("cineswift.jobs.expiration.executions", "result", result).increment();
        if (expired > 0) {
            meterRegistry.counter("cineswift.jobs.expiration.expired.count").increment(expired);
        }
        if (skipped > 0) {
            meterRegistry.counter("cineswift.jobs.expiration.skipped.count").increment(skipped);
        }
        if (failed > 0) {
            meterRegistry.counter("cineswift.jobs.expiration.failed.count").increment(failed);
        }
        meterRegistry.timer("cineswift.jobs.expiration.duration").record(durationMs, TimeUnit.MILLISECONDS);
    }

    public void recordRefundRecoveryJob(String result, int candidates, int completed, long durationMs) {
        recordRefundRecoveryJob(result, candidates, completed, 0, 0, durationMs);
    }

    public void recordRefundRecoveryJob(String result, int candidates, int completed, int skipped, int failed, long durationMs) {
        meterRegistry.counter("cineswift.jobs.refund.recovery.executions", "result", result).increment();
        if (completed > 0) {
            meterRegistry.counter("cineswift.jobs.refund.recovery.processed.count").increment(completed);
        }
        if (skipped > 0) {
            meterRegistry.counter("cineswift.jobs.refund.recovery.skipped.count").increment(skipped);
        }
        if (failed > 0) {
            meterRegistry.counter("cineswift.jobs.refund.recovery.failed.count").increment(failed);
        }
        meterRegistry.timer("cineswift.jobs.refund.recovery.duration").record(durationMs, TimeUnit.MILLISECONDS);
    }
}

