package com.cineswift.booking.api.exception;

public class HoldAccessDeniedException extends RuntimeException {
    public HoldAccessDeniedException(String message) {
        super(message);
    }
}

