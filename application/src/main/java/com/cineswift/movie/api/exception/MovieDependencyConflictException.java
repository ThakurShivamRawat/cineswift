package com.cineswift.movie.api.exception;

import com.cineswift.common.exception.ConflictException;

public class MovieDependencyConflictException extends ConflictException {

    public MovieDependencyConflictException(Long movieId) {
        super("Cannot delete movie with id " + movieId + " because active movie releases exist");
    }

    public MovieDependencyConflictException(String message) {
        super(message);
    }

    public MovieDependencyConflictException(String message, Throwable cause) {
        super(message, cause);
    }
}
