package com.cineswift.movie.api.exception;

import com.cineswift.common.exception.ConflictException;

public class DuplicateLanguageException extends ConflictException {
    public DuplicateLanguageException(String languageName) {
        super("Language already exists with name: " + languageName);
    }
}
