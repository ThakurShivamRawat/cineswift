package com.cineswift.movie.api.exception;

import com.cineswift.common.exception.ConflictException;

public class ProjectionDependencyConflictException extends ConflictException {

    public ProjectionDependencyConflictException(String message) {
        super(message);
    }

    public ProjectionDependencyConflictException(String message, Throwable cause) {
        super(message, cause);
    }
}
