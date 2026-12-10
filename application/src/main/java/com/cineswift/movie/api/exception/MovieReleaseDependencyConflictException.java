package com.cineswift.movie.api.exception;

import com.cineswift.common.exception.ConflictException;

public class MovieReleaseDependencyConflictException extends ConflictException {

    public MovieReleaseDependencyConflictException(Long movieId, Long movieReleaseId) {
        super("Cannot delete movie release (" + movieId + ", " + movieReleaseId + ") because existing records reference it");
    }

    public MovieReleaseDependencyConflictException(String message) {
        super(message);
    }

    public MovieReleaseDependencyConflictException(String message, Throwable cause) {
        super(message, cause);
    }
}
