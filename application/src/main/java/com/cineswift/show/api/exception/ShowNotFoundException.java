package com.cineswift.show.api.exception;

import com.cineswift.common.exception.ResourceNotFoundException;

public class ShowNotFoundException extends ResourceNotFoundException {

    public ShowNotFoundException(Long showId) {
        super("Show not found with id: " + showId);
    }
}
