package com.cineswift.movie.api.exception;

import com.cineswift.common.exception.ConflictException;

public class DuplicateMovieProjectionException extends ConflictException {

    public DuplicateMovieProjectionException(Long movieId, Long projectionId) {
        super(String.format("Movie with id %d is already associated with projection id %d", movieId, projectionId));
    }
}
