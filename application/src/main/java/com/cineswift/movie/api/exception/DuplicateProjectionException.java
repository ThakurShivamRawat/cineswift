package com.cineswift.movie.api.exception;

import com.cineswift.common.exception.ConflictException;

public class DuplicateProjectionException extends ConflictException {

    public DuplicateProjectionException(String projectionName) {
        super("Projection format already exists with name: " + projectionName);
    }
}
