package com.cineswift.movie.api.exception;

import com.cineswift.common.exception.ResourceNotFoundException;

public class MovieReleaseNotFoundException extends ResourceNotFoundException {
    public MovieReleaseNotFoundException(Long movieId, Long releaseId) {
        super("Movie release not found for movie id: " + movieId + " and release id: " + releaseId);
    }
}
