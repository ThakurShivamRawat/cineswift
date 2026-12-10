package com.cineswift.movie.api.exception;

import com.cineswift.common.exception.ConflictException;

public class DuplicateMovieReleaseException extends ConflictException {
    public DuplicateMovieReleaseException(Long movieId, Long releaseId) {
        super("Movie release already exists for movie id: " + movieId + " and release id: " + releaseId);
    }
}
