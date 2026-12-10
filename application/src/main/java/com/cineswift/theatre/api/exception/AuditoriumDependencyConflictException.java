package com.cineswift.theatre.api.exception;

import com.cineswift.common.exception.ConflictException;

public class AuditoriumDependencyConflictException extends ConflictException {

    public AuditoriumDependencyConflictException(String message) {
        super(message);
    }

    public AuditoriumDependencyConflictException(String message, Throwable cause) {
        super(message, cause);
    }
}

