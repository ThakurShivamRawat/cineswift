package com.cineswift.movie.api.exception;

import com.cineswift.common.exception.ResourceNotFoundException;

public class GenreNotFoundException extends ResourceNotFoundException {
    public GenreNotFoundException(Long id) {
        super("Genre not found with id: " + id);
    }
}
