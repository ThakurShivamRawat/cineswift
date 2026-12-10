package com.cineswift.common.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

@SpringBootTest
class ApplicationMetricsIntegrationTest {

    @Autowired
    private CineSwiftMetrics cineswiftMetrics;

    @Autowired
    private MeterRegistry meterRegistry;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    @DisplayName("Cache metrics record hits, misses, and redis errors with bounded cardinality")
    void cacheMetricsRecording() {
        double beforeHit = getCounterCount("cineswift.cache.inventory.requests", "result", "hit");
        double beforeMiss = getCounterCount("cineswift.cache.inventory.requests", "result", "miss");
        double beforeError = getCounterCount("cineswift.cache.inventory.requests", "result", "redis_error");

        cineswiftMetrics.recordCacheRequest("hit");
        cineswiftMetrics.recordCacheRequest("miss");
        cineswiftMetrics.recordCacheRequest("redis_error");

        assertThat(getCounterCount("cineswift.cache.inventory.requests", "result", "hit"))
                .isEqualTo(beforeHit + 1.0);
        assertThat(getCounterCount("cineswift.cache.inventory.requests", "result", "miss"))
                .isEqualTo(beforeMiss + 1.0);
        assertThat(getCounterCount("cineswift.cache.inventory.requests", "result", "redis_error"))
                .isEqualTo(beforeError + 1.0);
    }

    @Test
    @DisplayName("Lock metrics record acquisition outcome, release, and wait duration timer")
    void lockMetricsRecording() {
        double beforeAcq = getCounterCount("cineswift.lock.acquisitions",
                "lock_type", "hold:show", "result", "success");
        double beforeRelease = getCounterCount("cineswift.lock.releases",
                "lock_type", "hold:show", "result", "success");

        cineswiftMetrics.recordLockAcquisition("hold:show", "success");
        cineswiftMetrics.recordLockRelease("hold:show", "success");
        cineswiftMetrics.recordLockWaitDuration("hold:show", Duration.ofMillis(75));

        assertThat(getCounterCount("cineswift.lock.acquisitions",
                "lock_type", "hold:show", "result", "success"))
                .isEqualTo(beforeAcq + 1.0);
        assertThat(getCounterCount("cineswift.lock.releases",
                "lock_type", "hold:show", "result", "success"))
                .isEqualTo(beforeRelease + 1.0);

        Timer timer = meterRegistry.find("cineswift.lock.wait.duration")
                .tag("lock_type", "hold:show")
                .timer();
        assertThat(timer).isNotNull();
        assertThat(timer.count()).isGreaterThanOrEqualTo(1);
    }

    @Test
    @DisplayName("Post-commit callback records metrics only after transaction commit")
    void recordAfterCommitOnTransactionCommit() {
        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        AtomicBoolean actionExecuted = new AtomicBoolean(false);

        txTemplate.execute(status -> {
            cineswiftMetrics.recordAfterCommit(() -> actionExecuted.set(true));
            // Should not have executed yet while transaction is active
            assertThat(actionExecuted.get()).isFalse();
            return null;
        });

        // After successful commit, callback must have run
        assertThat(actionExecuted.get()).isTrue();
    }

    @Test
    @DisplayName("Post-commit callback does NOT record metrics when transaction rolls back")
    void recordAfterCommitSkippedOnTransactionRollback() {
        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        AtomicBoolean actionExecuted = new AtomicBoolean(false);

        try {
            txTemplate.execute(status -> {
                cineswiftMetrics.recordAfterCommit(() -> actionExecuted.set(true));
                status.setRollbackOnly();
                return null;
            });
        } catch (Exception ignored) {
        }

        // Because transaction rolled back, callback must NOT run
        assertThat(actionExecuted.get()).isFalse();
    }

    @Test
    @DisplayName("Post-commit callback executes immediately when no transaction synchronization is active")
    void recordAfterCommitWithoutActiveTransactionExecutesImmediately() {
        AtomicBoolean actionExecuted = new AtomicBoolean(false);
        cineswiftMetrics.recordAfterCommit(() -> actionExecuted.set(true));
        assertThat(actionExecuted.get()).isTrue();
    }

    @Test
    @DisplayName("Exceptions in post-commit metric callbacks are safely isolated and do not escape")
    void recordAfterCommitExceptionIsolation() {
        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);

        assertThatCode(() -> {
            txTemplate.execute(status -> {
                cineswiftMetrics.recordAfterCommit(() -> {
                    throw new RuntimeException("Metrics registry down or exception thrown");
                });
                return null;
            });
        }).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Domain metrics: booking, payment, and background job metrics are registered and incremented")
    void domainMetricsRegistration() {
        double beforeBooking = getCounterCount("cineswift.booking.reservations", "result", "created");
        double beforePaymentOutcome = getCounterCount("cineswift.payment.outcomes", "outcome", "SUCCESS");
        double beforeJob = getCounterCount("cineswift.jobs.expiration.executions", "result", "success");

        cineswiftMetrics.recordBookingCreatedCommitted();
        cineswiftMetrics.recordPaymentOutcomeCommitted("SUCCESS");
        cineswiftMetrics.recordExpirationJob("success", 2, 2, 120);

        assertThat(getCounterCount("cineswift.booking.reservations", "result", "created"))
                .isEqualTo(beforeBooking + 1.0);
        assertThat(getCounterCount("cineswift.payment.outcomes", "outcome", "SUCCESS"))
                .isEqualTo(beforePaymentOutcome + 1.0);
        assertThat(getCounterCount("cineswift.jobs.expiration.executions", "result", "success"))
                .isEqualTo(beforeJob + 1.0);
    }

    private double getCounterCount(String metricName, String... tags) {
        var search = meterRegistry.find(metricName);
        if (tags != null && tags.length >= 2) {
            for (int i = 0; i < tags.length; i += 2) {
                search = search.tag(tags[i], tags[i + 1]);
            }
        }
        Counter counter = search.counter();
        return counter != null ? counter.count() : 0.0;
    }
}

