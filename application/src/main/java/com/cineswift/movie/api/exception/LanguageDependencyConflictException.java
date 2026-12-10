package com.cineswift.movie.api.exception;

import com.cineswift.common.exception.ConflictException;

public class LanguageDependencyConflictException extends ConflictException {
    public LanguageDependencyConflictException(Long languageId) {
        super("Cannot delete language with id " + languageId + " because movie releases are currently associated with it");
    }
}
