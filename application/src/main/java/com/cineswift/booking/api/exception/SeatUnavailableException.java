package com.cineswift.booking.api.exception;

import com.cineswift.common.exception.ConflictException;

public class SeatUnavailableException extends ConflictException {
    public SeatUnavailableException(String message) {
        super(message);
    }
}

