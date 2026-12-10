package com.cineswift.schedule.api.exception;

import com.cineswift.common.exception.ConflictException;

public class DuplicateScheduleMovieReleaseException extends ConflictException {

    public DuplicateScheduleMovieReleaseException(Long scheduleId, Long movieId, Long movieReleaseId) {
        super(String.format("Movie release (movieId=%d, releaseId=%d) is already scheduled in schedule %d",
                movieId, movieReleaseId, scheduleId));
    }
}
