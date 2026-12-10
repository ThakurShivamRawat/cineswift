package com.cineswift.schedule.internal.service;

import com.cineswift.schedule.api.model.ScheduleStatus;
import com.cineswift.schedule.internal.repository.ScheduleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class ScheduleExpirationWorker {

    private final ScheduleRepository scheduleRepository;
    private final ScheduleExpirationProcessor processor;
    private final Clock clock;

    public int expirePastSchedulesBatch() {
        return expirePastSchedulesBatch(50);
    }

    public int expirePastSchedulesBatch(int limit) {
        LocalDate currentDate = LocalDate.now(clock);
        int totalExpired = 0;
        Long lastSeenId = 0L;
        int pageSize = Math.min(limit, 50);

        while (totalExpired < limit) {
            List<Long> page = scheduleRepository.findCandidateScheduleIdsForExpirationKeyset(
                    lastSeenId,
                    currentDate,
                    List.of(ScheduleStatus.DRAFT, ScheduleStatus.ACTIVE, ScheduleStatus.INACTIVE),
                    PageRequest.of(0, pageSize)
            );

            if (page.isEmpty()) {
                break;
            }

            for (Long scheduleId : page) {
                lastSeenId = scheduleId; // Advance keyset cursor past this candidate
                try {
                    ScheduleExpirationProcessor.ScheduleExpirationResult res =
                            processor.expireSingleSchedule(scheduleId, currentDate);
                    if (res == ScheduleExpirationProcessor.ScheduleExpirationResult.EXPIRED) {
                        totalExpired++;
                        if (totalExpired >= limit) {
                            break;
                        }
                    }
                } catch (Exception ex) {
                    log.error("Failed to expire schedule {}: {}", scheduleId, ex.getMessage(), ex);
                }
            }
        }
        return totalExpired;
    }
}
