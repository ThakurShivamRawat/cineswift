package com.cineswift.schedule.api.exception;

import com.cineswift.common.exception.ConflictException;

public class ScheduleDependencyConflictException extends ConflictException {

    public ScheduleDependencyConflictException(String message) {
        super(message);
    }

    public ScheduleDependencyConflictException(String message, Throwable cause) {
        super(message, cause);
    }
}
