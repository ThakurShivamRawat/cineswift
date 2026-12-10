package com.cineswift.booking.api.exception;

import com.cineswift.common.exception.ResourceNotFoundException;

public class HoldNotFoundException extends ResourceNotFoundException {
    public HoldNotFoundException(String message) {
        super(message);
    }
}

