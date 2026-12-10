package com.cineswift.show.api.exception;

import com.cineswift.common.exception.ConflictException;

public class ShowTimeConflictException extends ConflictException {

    public ShowTimeConflictException(String message) {
        super(message);
    }
}
