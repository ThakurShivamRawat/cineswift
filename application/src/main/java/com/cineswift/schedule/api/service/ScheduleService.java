package com.cineswift.schedule.api.service;

import com.cineswift.schedule.api.dto.AddMovieReleaseToScheduleRequest;
import com.cineswift.schedule.api.dto.CreateScheduleRequest;
import com.cineswift.schedule.api.dto.DeactivateScheduleRequest;
import com.cineswift.schedule.api.dto.ScheduleMovieReleaseReference;
import com.cineswift.schedule.api.dto.ScheduleResponse;
import com.cineswift.schedule.api.dto.UpdateScheduleRequest;

import java.util.List;

public interface ScheduleService {

    ScheduleResponse createSchedule(CreateScheduleRequest request, Long authenticatedUserId, boolean isAdmin);

    ScheduleResponse getScheduleById(Long scheduleId);

    ScheduleResponse getVisibleScheduleById(Long scheduleId);

    List<ScheduleResponse> getSchedulesByTheatre(Long theatreId);

    ScheduleResponse updateSchedule(Long scheduleId, UpdateScheduleRequest request, Long authenticatedUserId, boolean isAdmin);

    ScheduleResponse publishSchedule(Long scheduleId, Long authenticatedUserId, boolean isAdmin);

    ScheduleResponse deactivateSchedule(Long scheduleId, DeactivateScheduleRequest request, Long authenticatedUserId, boolean isAdmin);

    void deleteSchedule(Long scheduleId, Long authenticatedUserId, boolean isAdmin);

    ScheduleMovieReleaseReference addMovieReleaseToSchedule(Long scheduleId, AddMovieReleaseToScheduleRequest request, Long authenticatedUserId, boolean isAdmin);

    List<ScheduleMovieReleaseReference> getMovieReleasesForSchedule(Long scheduleId);

    List<ScheduleMovieReleaseReference> getVisibleMovieReleasesForSchedule(Long scheduleId);

    void removeMovieReleaseFromSchedule(Long scheduleId, Long movieId, Long movieReleaseId, Long authenticatedUserId, boolean isAdmin);

    boolean isMovieReleaseScheduled(Long scheduleId, Long movieId, Long movieReleaseId);

    ScheduleResponse lockScheduleForShare(Long scheduleId);

    ScheduleResponse lockScheduleForUpdate(Long scheduleId);

    void deactivateAllSchedulesForTheatres(List<Long> theatreIds);

    ScheduleResponse reactivateSchedule(Long scheduleId, Long authenticatedUserId, boolean isAdmin);

    default ScheduleResponse reactivateSchedule(Long scheduleId, Long adminUserId) {
        return reactivateSchedule(scheduleId, adminUserId, true);
    }
}
