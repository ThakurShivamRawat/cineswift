package com.cineswift.payment.internal.service;

import com.cineswift.booking.api.service.BookingService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

@Service
@Slf4j
public class PaymentExpirationService {

    private final BookingService bookingService;
    private final PaymentExpirationWorker paymentExpirationWorker;
    private final com.cineswift.common.observability.CineSwiftMetrics cineSwiftMetrics;
    private final Clock clock;

    public PaymentExpirationService(
            BookingService bookingService,
            PaymentExpirationWorker paymentExpirationWorker,
            com.cineswift.common.observability.CineSwiftMetrics cineSwiftMetrics) {
        this(bookingService, paymentExpirationWorker, cineSwiftMetrics,
                Clock.system(ZoneId.of("Asia/Kolkata")));
    }

    @Autowired
    public PaymentExpirationService(
            BookingService bookingService,
            PaymentExpirationWorker paymentExpirationWorker,
            com.cineswift.common.observability.CineSwiftMetrics cineSwiftMetrics,
            Clock clock) {
        this.bookingService = bookingService;
        this.paymentExpirationWorker = paymentExpirationWorker;
        this.cineSwiftMetrics = cineSwiftMetrics;
        this.clock = clock;
    }

    private Clock effectiveClock() {
        return clock != null ? clock : Clock.system(ZoneId.of("Asia/Kolkata"));
    }

    /**
     * Non-transactional batch coordinator.
     * Candidate IDs are fetched via SKIP LOCKED. Each booking expiration runs in an
     * independent REQUIRES_NEW transaction that acquires and re-validates its own locks.
     */
    public int expirePendingBookingsBatch(int batchSize) {
        String executionId = "job-expiration-" + java.util.UUID.randomUUID();
        org.slf4j.MDC.put("executionId", executionId);
        long start = System.currentTimeMillis();

        try {
            Instant now = Instant.now(effectiveClock());
            List<Long> expiredBookingIds = bookingService.getExpiredPendingBookingIds(now, batchSize);
            int candidates = expiredBookingIds.size();

            if (candidates == 0) {
                long durationMs = System.currentTimeMillis() - start;
                cineSwiftMetrics.recordExpirationJob("success", 0, 0, 0, 0, durationMs);
                return 0;
            }

            int expired = 0;
            int skipped = 0;
            int failed = 0;

            for (Long bookingId : expiredBookingIds) {
                try {
                    ExpirationResult result = paymentExpirationWorker.expireSingleBooking(bookingId);
                    if (result == ExpirationResult.EXPIRED) {
                        expired++;
                    } else {
                        skipped++;
                    }
                } catch (Exception e) {
                    failed++;
                    log.error("Unexpected error in expiration coordinator for booking {}", bookingId, e);
                }
            }

            long durationMs = System.currentTimeMillis() - start;
            String outcome;
            if (failed == 0) {
                outcome = "success";
            } else if (expired > 0) {
                outcome = "partial_failure";
            } else {
                outcome = "failure";
            }

            log.info("PaymentExpirationJob: candidates={} expired={} skipped={} failed={} durationMs={} result={}",
                    candidates, expired, skipped, failed, durationMs, outcome);
            cineSwiftMetrics.recordExpirationJob(outcome, candidates, expired, skipped, failed, durationMs);

            return expired;
        } finally {
            org.slf4j.MDC.remove("executionId");
        }
    }
}
