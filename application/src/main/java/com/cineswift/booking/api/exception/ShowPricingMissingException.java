package com.cineswift.booking.api.exception;

import com.cineswift.common.exception.ConflictException;

public class ShowPricingMissingException extends ConflictException {
    public ShowPricingMissingException(String message) {
        super(message);
    }
}

