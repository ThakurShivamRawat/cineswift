package com.cineswift.movie.api.exception;

import com.cineswift.common.exception.ResourceNotFoundException;

public class LanguageNotFoundException extends ResourceNotFoundException {
    public LanguageNotFoundException(Long id) {
        super("Language not found with id: " + id);
    }
}
