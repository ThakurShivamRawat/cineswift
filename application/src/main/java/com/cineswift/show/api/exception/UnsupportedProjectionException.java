package com.cineswift.show.api.exception;

public class UnsupportedProjectionException extends IllegalArgumentException {

    public UnsupportedProjectionException(Long movieId, Long projectionId) {
        super(String.format("Movie with id %d does not support projection format with id %d", movieId, projectionId));
    }
}
