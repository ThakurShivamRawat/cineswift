package com.cineswift.movie.api.service;

import com.cineswift.movie.api.dto.AddProjectionToMovieRequest;
import com.cineswift.movie.api.dto.ProjectionResponse;

import java.util.List;

public interface MovieProjectionService {

    ProjectionResponse addProjectionToMovie(Long movieId, AddProjectionToMovieRequest request);

    List<ProjectionResponse> getProjectionsForMovie(Long movieId);

    List<ProjectionResponse> getProjectionsForMovie(Long movieId, boolean isAdmin);

    void removeProjectionFromMovie(Long movieId, Long projectionId);

    boolean isProjectionSupportedByMovie(Long movieId, Long projectionId);
}
