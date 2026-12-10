package com.cineswift.movie.api.exception;

import com.cineswift.common.exception.ConflictException;

public class GenreDependencyConflictException extends ConflictException {
    public GenreDependencyConflictException(Long genreId) {
        super("Cannot delete genre with id " + genreId + " because movies are currently associated with it");
    }
}
