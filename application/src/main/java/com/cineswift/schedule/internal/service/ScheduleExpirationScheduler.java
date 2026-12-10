package com.cineswift.schedule.internal.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class ScheduleExpirationScheduler {

    private final ScheduleExpirationWorker worker;

    @Scheduled(fixedDelayString = "${cineswift.schedule.expiration-poll-interval-ms:5000}")
    public void scheduleExpiration() {
        try {
            int expired = worker.expirePastSchedulesBatch(50);
            if (expired > 0) {
                log.info("Schedule expiration scheduler processed {} expired schedules", expired);
            }
        } catch (Exception e) {
            log.error("Error during scheduled schedule expiration", e);
        }
    }
}
