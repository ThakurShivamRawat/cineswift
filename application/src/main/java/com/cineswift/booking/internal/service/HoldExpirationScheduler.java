package com.cineswift.booking.internal.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
@RequiredArgsConstructor
@Slf4j
public class HoldExpirationScheduler {

    private final ObjectProvider<TaskScheduler> taskSchedulerProvider;
    private final HoldExpirationService holdExpirationService;
    private final HoldExpirationWorker holdExpirationWorker;

    @Value("${cineswift.scheduling.enabled:true}")
    private boolean schedulingEnabled = true;

    /**
     * Schedules expiration work at the exact holdExpiresAt instant.
     * Invoked strictly after transaction commit. If task registration fails,
     * logs a warning and relies on the recurring recovery scan.
     */
    public void scheduleHoldExpiration(String holdId, Instant expiresAt) {
        if (!schedulingEnabled) {
            log.debug("Scheduling disabled; skipping expiry-time registration for hold {}", holdId);
            return;
        }
        if (holdId == null || expiresAt == null) {
            return;
        }
        try {
            TaskScheduler taskScheduler = taskSchedulerProvider.getIfAvailable();
            if (taskScheduler == null) {
                log.debug("TaskScheduler not available; hold {} expiration will be handled on demand or via recovery scan.", holdId);
                return;
            }
            taskScheduler.schedule(() -> {
                try {
                    holdExpirationWorker.reclaimSingleHoldGroup(holdId);
                } catch (Exception e) {
                    log.error("Error executing expiry-time task for hold {}", holdId, e);
                }
            }, expiresAt);
            log.debug("Successfully scheduled expiry-time dispatch for hold {} at {}", holdId, expiresAt);
        } catch (Exception e) {
            log.warn("Failed to register expiry-time TaskScheduler task for hold {}: {}. Will rely on recurring recovery scan.",
                    holdId, e.getMessage());
        }
    }

    /**
     * Bounded recurring database scan (~1s default) to recover missed tasks and detect overdue holds.
     */
    @Scheduled(fixedDelayString = "${cineswift.hold.expiration-poll-interval-ms:1000}")
    public void scheduleRecurringHoldExpirationScan() {
        if (!schedulingEnabled) {
            return;
        }
        try {
            holdExpirationService.reclaimExpiredHoldsBatch(50);
        } catch (Exception e) {
            log.error("Error during recurring hold expiration scan: {}", e.getMessage(), e);
        }
    }

    /**
     * Multi-batch bounded startup recovery to drain backlog of expired holds from offline downtime.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        if (!schedulingEnabled) {
            log.debug("Scheduling disabled; skipping startup hold expiration drain.");
            return;
        }
        try {
            log.info("Starting startup drain of overdue holds...");
            int drained = holdExpirationService.drainAllExpiredHoldsStartup(50, 20);
            log.info("Completed startup drain of overdue holds. Total groups reclaimed: {}", drained);
        } catch (Exception e) {
            log.error("Error during startup hold expiration recovery: {}", e.getMessage(), e);
        }
    }
}
