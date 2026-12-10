package com.cineswift.movie.api.exception;

import com.cineswift.common.exception.ResourceNotFoundException;

public class MovieProjectionNotFoundException extends ResourceNotFoundException {

    public MovieProjectionNotFoundException(Long movieId, Long projectionId) {
        super(String.format("Projection %d is not associated with movie %d", projectionId, movieId));
    }
}
