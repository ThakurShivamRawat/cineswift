package com.cineswift.schedule.internal.service;

import com.cineswift.schedule.api.model.ScheduleStatus;
import com.cineswift.schedule.internal.model.Schedule;
import com.cineswift.schedule.internal.repository.ScheduleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

@Service
@RequiredArgsConstructor
@Slf4j
public class ScheduleExpirationProcessor {

    private final ScheduleRepository scheduleRepository;

    public enum ScheduleExpirationResult {
        EXPIRED,
        SKIPPED
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public ScheduleExpirationResult expireSingleSchedule(Long scheduleId, LocalDate currentDate) {
        if (scheduleId == null) {
            return ScheduleExpirationResult.SKIPPED;
        }

        Schedule schedule = scheduleRepository.findByIdForUpdate(scheduleId).orElse(null);
        if (schedule == null) {
            return ScheduleExpirationResult.SKIPPED;
        }

        // Recheck under lock: already EXPIRED schedules remain unchanged
        if (schedule.getScheduleStatus() == ScheduleStatus.EXPIRED) {
            return ScheduleExpirationResult.SKIPPED;
        }

        // Must be past toDate and in DRAFT, ACTIVE, or INACTIVE
        if (schedule.getToDate().isBefore(currentDate) &&
                (schedule.getScheduleStatus() == ScheduleStatus.DRAFT ||
                 schedule.getScheduleStatus() == ScheduleStatus.ACTIVE ||
                 schedule.getScheduleStatus() == ScheduleStatus.INACTIVE)) {

            ScheduleStatus previousStatus = schedule.getScheduleStatus();
            schedule.setScheduleStatus(ScheduleStatus.EXPIRED);
            scheduleRepository.save(schedule);
            log.info("Expired schedule {} with toDate {} (previous status: {})",
                    scheduleId, schedule.getToDate(), previousStatus);
            return ScheduleExpirationResult.EXPIRED;
        }

        return ScheduleExpirationResult.SKIPPED;
    }
}
