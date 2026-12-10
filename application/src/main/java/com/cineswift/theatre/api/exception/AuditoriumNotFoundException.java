package com.cineswift.theatre.api.exception;

import com.cineswift.common.exception.ResourceNotFoundException;

public class AuditoriumNotFoundException extends ResourceNotFoundException {

    public AuditoriumNotFoundException(Long auditoriumId) {
        super(String.format("Auditorium not found with id: %d", auditoriumId));
    }

    public AuditoriumNotFoundException(String message) {
        super(message);
    }
}
