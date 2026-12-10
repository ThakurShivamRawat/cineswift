package com.cineswift.booking.api.exception;

import com.cineswift.common.exception.ConflictException;

public class HoldExpiredException extends ConflictException {
    public HoldExpiredException(String message) {
        super(message);
    }
}

