package com.cineswift.payment;

import com.cineswift.payment.internal.service.PaymentExpirationService;
import com.cineswift.payment.internal.service.PaymentRefundRecoveryWorker;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class BackgroundJobDiagnosticsIntegrationTest {

    @Autowired
    private PaymentExpirationService paymentExpirationService;

    @Autowired
    private PaymentRefundRecoveryWorker paymentRefundRecoveryWorker;

    @Autowired
    private MeterRegistry meterRegistry;

    @Test
    @DisplayName("PaymentExpirationService sets executionId MDC, cleans it up, and records job execution metrics")
    void paymentExpirationDiagnostics() {
        double beforeExec = getCounterCount("cineswift.jobs.expiration.executions", "result", "success");

        // Run scheduled expiration task directly
        paymentExpirationService.expirePendingBookingsBatch(50);

        // MDC must be safely cleared after job execution
        assertThat(MDC.get("executionId")).isNull();

        // Metrics must record the execution
        double afterExec = getCounterCount("cineswift.jobs.expiration.executions", "result", "success");
        assertThat(afterExec).isEqualTo(beforeExec + 1.0);

        Timer timer = meterRegistry.find("cineswift.jobs.expiration.duration").timer();
        assertThat(timer).isNotNull();
        assertThat(timer.count()).isGreaterThanOrEqualTo(1);
    }

    @Test
    @DisplayName("PaymentRefundRecoveryWorker sets executionId MDC, cleans it up, and records job execution metrics")
    void refundRecoveryDiagnostics() {
        double beforeExec = getCounterCount("cineswift.jobs.refund.recovery.executions", "result", "success");

        // Run scheduled refund recovery task directly
        paymentRefundRecoveryWorker.recoverPendingRefunds();

        // MDC must be safely cleared after job execution
        assertThat(MDC.get("executionId")).isNull();

        // Metrics must record the execution
        double afterExec = getCounterCount("cineswift.jobs.refund.recovery.executions", "result", "success");
        assertThat(afterExec).isEqualTo(beforeExec + 1.0);

        Timer timer = meterRegistry.find("cineswift.jobs.refund.recovery.duration").timer();
        assertThat(timer).isNotNull();
        assertThat(timer.count()).isGreaterThanOrEqualTo(1);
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
