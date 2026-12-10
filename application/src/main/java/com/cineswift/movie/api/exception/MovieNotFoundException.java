package com.cineswift.movie.api.exception;

import com.cineswift.common.exception.ResourceNotFoundException;

public class MovieNotFoundException extends ResourceNotFoundException {
    public MovieNotFoundException(Long id) {
        super("Movie not found with id: " + id);
    }
}
