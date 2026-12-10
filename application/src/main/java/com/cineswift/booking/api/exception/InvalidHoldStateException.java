package com.cineswift.booking.api.exception;

import com.cineswift.common.exception.ConflictException;

public class InvalidHoldStateException extends ConflictException {
    public InvalidHoldStateException(String message) {
        super(message);
    }
}

