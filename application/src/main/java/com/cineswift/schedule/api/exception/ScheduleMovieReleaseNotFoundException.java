package com.cineswift.schedule.api.exception;

import com.cineswift.common.exception.ResourceNotFoundException;

public class ScheduleMovieReleaseNotFoundException extends ResourceNotFoundException {

    public ScheduleMovieReleaseNotFoundException(Long scheduleId, Long movieId, Long movieReleaseId) {
        super(String.format("Movie release (movieId=%d, releaseId=%d) not found in schedule %d",
                movieId, movieReleaseId, scheduleId));
    }
}
