package com.cineswift.show.internal.service;

import com.cineswift.show.api.model.ShowStatus;
import com.cineswift.show.internal.repository.ShowRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class ShowCompletionWorker {

    private final ShowRepository showRepository;
    private final ShowCompletionProcessor processor;
    private final Clock clock;

    public int completePastShowsBatch() {
        return completePastShowsBatch(50);
    }

    public int completePastShowsBatch(int limit) {
        if (limit <= 0) {
            return 0;
        }
        LocalDateTime currentDateTime = LocalDateTime.now(clock);
        LocalDate currentDate = currentDateTime.toLocalDate();
        LocalTime currentTime = currentDateTime.toLocalTime();

        int totalCompleted = 0;
        Long lastSeenId = 0L;
        int pageSize = Math.min(limit, 50);

        while (totalCompleted < limit) {
            List<Long> page = showRepository.findCandidateShowIdsForCompletionKeyset(
                    lastSeenId,
                    ShowStatus.SCHEDULED,
                    currentDate,
                    currentTime,
                    PageRequest.of(0, pageSize)
            );

            if (page.isEmpty()) {
                break;
            }

            for (Long showId : page) {
                lastSeenId = showId; // Advance keyset cursor past this candidate
                try {
                    ShowCompletionProcessor.ShowCompletionResult res =
                            processor.completeSingleShow(showId, currentDateTime);
                    if (res == ShowCompletionProcessor.ShowCompletionResult.COMPLETED) {
                        totalCompleted++;
                        if (totalCompleted >= limit) {
                            break;
                        }
                    }
                } catch (Exception ex) {
                    log.error("Failed to complete show {}: {}", showId, ex.getMessage(), ex);
                }
            }
        }
        return totalCompleted;
    }
}
