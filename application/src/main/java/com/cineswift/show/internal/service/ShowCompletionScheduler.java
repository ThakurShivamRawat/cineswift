package com.cineswift.show.internal.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class ShowCompletionScheduler {

    private final ShowCompletionWorker worker;

    @Scheduled(fixedDelayString = "${cineswift.show.completion-poll-interval-ms:5000}")
    public void scheduleShowCompletion() {
        try {
            int completed = worker.completePastShowsBatch(50);
            if (completed > 0) {
                log.info("Show completion scheduler completed {} shows", completed);
            }
        } catch (Exception e) {
            log.error("Error during scheduled show completion", e);
        }
    }
}
