package com.cineswift.show.api.exception;

public class MovieReleaseNotScheduledException extends IllegalArgumentException {

    public MovieReleaseNotScheduledException(Long movieId, Long movieReleaseId, Long scheduleId) {
        super(String.format("Movie release (movieId=%d, movieReleaseId=%d) is not programmed in schedule %d",
                movieId, movieReleaseId, scheduleId));
    }
}
