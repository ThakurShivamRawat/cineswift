package com.cineswift.booking.api.exception;

import com.cineswift.common.exception.ConflictException;

public class ShowInventoryIntegrityException extends ConflictException {

    public ShowInventoryIntegrityException(String message) {
        super(message);
    }

    public ShowInventoryIntegrityException(String message, Throwable cause) {
        super(message, cause);
    }
}

