package com.cineswift.theatre.api.exception;

import com.cineswift.common.exception.ResourceNotFoundException;

public class TheatreNotFoundException extends ResourceNotFoundException {

    public TheatreNotFoundException(Long theatreId) {
        super(String.format("Theatre not found with id: %d", theatreId));
    }

    public TheatreNotFoundException(String message) {
        super(message);
    }
}
