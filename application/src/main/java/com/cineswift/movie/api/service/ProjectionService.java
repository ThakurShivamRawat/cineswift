package com.cineswift.movie.api.service;

import com.cineswift.movie.api.dto.CreateProjectionRequest;
import com.cineswift.movie.api.dto.ProjectionResponse;
import com.cineswift.movie.api.dto.UpdateProjectionRequest;

import java.util.List;

public interface ProjectionService {

    ProjectionResponse createProjection(CreateProjectionRequest request);

    ProjectionResponse getProjectionById(Long projectionId);

    ProjectionResponse getProjectionById(Long projectionId, boolean isAdmin);

    List<ProjectionResponse> getAllProjections();

    List<ProjectionResponse> getAllProjections(boolean isAdmin);

    ProjectionResponse updateProjection(Long projectionId, UpdateProjectionRequest request);

    void deactivateProjection(Long projectionId);

    ProjectionResponse reactivateProjection(Long projectionId);

    void deleteProjection(Long projectionId);

    boolean existsById(Long projectionId);

    boolean isProjectionActive(Long projectionId);

    ProjectionResponse lockProjectionForShare(Long projectionId);
}
