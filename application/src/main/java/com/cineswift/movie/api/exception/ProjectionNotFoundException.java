package com.cineswift.movie.api.exception;

import com.cineswift.common.exception.ResourceNotFoundException;

public class ProjectionNotFoundException extends ResourceNotFoundException {

    public ProjectionNotFoundException(Long projectionId) {
        super("Projection not found with id: " + projectionId);
    }
}
