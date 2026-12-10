package com.cineswift.movie.api.exception;

import com.cineswift.common.exception.ConflictException;

public class DuplicateGenreException extends ConflictException {
    public DuplicateGenreException(String genreName) {
        super("Genre already exists with name: " + genreName);
    }
}
