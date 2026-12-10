package com.cineswift.movie.internal.service;

import com.cineswift.common.util.DatabaseConstraintUtils;
import com.cineswift.movie.api.dto.CreateProjectionRequest;
import com.cineswift.movie.api.dto.ProjectionResponse;
import com.cineswift.movie.api.dto.UpdateProjectionRequest;
import com.cineswift.movie.api.exception.DuplicateProjectionException;
import com.cineswift.movie.api.exception.ProjectionDependencyConflictException;
import com.cineswift.movie.api.exception.ProjectionNotFoundException;
import com.cineswift.movie.api.model.ProjectionStatus;
import com.cineswift.movie.api.service.ProjectionService;
import com.cineswift.movie.api.spi.ProjectionDeactivationGuard;
import com.cineswift.movie.internal.mapper.ProjectionMapper;
import com.cineswift.movie.internal.model.Projection;
import com.cineswift.movie.internal.repository.MovieProjectionRepository;
import com.cineswift.movie.internal.repository.ProjectionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Slf4j
public class ProjectionServiceImpl implements ProjectionService {

    private final ProjectionRepository projectionRepository;
    private final MovieProjectionRepository movieProjectionRepository;
    private final ProjectionMapper projectionMapper;
    private final ProjectionDeactivationGuard projectionDeactivationGuard;

    @Override
    @Transactional
    public ProjectionResponse createProjection(CreateProjectionRequest request) {
        String normalizedName = normalizeProjectionName(request.getProjectionName());

        if (projectionRepository.existsByNormalizedName(normalizedName)) {
            throw new DuplicateProjectionException(normalizedName);
        }

        Projection projection = Projection.builder()
                .projectionName(normalizedName)
                .projectionStatus(ProjectionStatus.ACTIVE)
                .build();

        try {
            Projection saved = projectionRepository.save(projection);
            projectionRepository.flush();
            log.info("Created projection format: id={}, name={}, status={}",
                    saved.getProjectionId(), saved.getProjectionName(), saved.getProjectionStatus());
            return projectionMapper.toResponse(saved);
        } catch (DataIntegrityViolationException ex) {
            if (DatabaseConstraintUtils.isConstraintViolation(ex, "uk_projections_normalized_name", "uk_projections_projection_name")) {
                log.warn("Database unique constraint violation on projection name: {}", normalizedName);
                throw new DuplicateProjectionException(normalizedName);
            }
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public ProjectionResponse getProjectionById(Long projectionId) {
        return getProjectionById(projectionId, true);
    }

    @Override
    @Transactional(readOnly = true)
    public ProjectionResponse getProjectionById(Long projectionId, boolean isAdmin) {
        Projection projection = findProjectionById(projectionId);
        if (!isAdmin && projection.getProjectionStatus() == ProjectionStatus.INACTIVE) {
            throw new ProjectionNotFoundException(projectionId);
        }
        return projectionMapper.toResponse(projection);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProjectionResponse> getAllProjections() {
        return getAllProjections(true);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProjectionResponse> getAllProjections(boolean isAdmin) {
        List<Projection> list = isAdmin
                ? projectionRepository.findAllOrdered()
                : projectionRepository.findByProjectionStatusOrdered(ProjectionStatus.ACTIVE);
        return projectionMapper.toResponseList(list);
    }

    @Override
    @Transactional
    public ProjectionResponse updateProjection(Long projectionId, UpdateProjectionRequest request) {
        Projection projection = findProjectionById(projectionId);
        String normalizedName = normalizeProjectionName(request.getProjectionName());

        if (projectionRepository.existsByNormalizedNameAndProjectionIdNot(normalizedName, projectionId)) {
            throw new DuplicateProjectionException(normalizedName);
        }

        projection.setProjectionName(normalizedName);
        try {
            Projection updated = projectionRepository.save(projection);
            projectionRepository.flush();
            log.info("Updated projection format: id={}, name={}", updated.getProjectionId(), updated.getProjectionName());
            return projectionMapper.toResponse(updated);
        } catch (DataIntegrityViolationException ex) {
            if (DatabaseConstraintUtils.isConstraintViolation(ex, "uk_projections_normalized_name", "uk_projections_projection_name")) {
                log.warn("Database unique constraint violation on projection name during update: {}", normalizedName);
                throw new DuplicateProjectionException(normalizedName);
            }
            throw ex;
        }
    }

    @Override
    @Transactional
    public void deactivateProjection(Long projectionId) {
        Projection projection = projectionRepository.findByIdForUpdate(projectionId)
                .orElseThrow(() -> new ProjectionNotFoundException(projectionId));

        if (projection.getProjectionStatus() == ProjectionStatus.INACTIVE) {
            log.debug("Projection format already inactive: id={}", projectionId);
            return;
        }

        projectionDeactivationGuard.validateCanDeactivateProjection(projectionId);

        projection.setProjectionStatus(ProjectionStatus.INACTIVE);
        projectionRepository.save(projection);
        projectionRepository.flush();
        log.info("Deactivated projection format: id={}, name={}", projectionId, projection.getProjectionName());
    }

    @Override
    @Transactional
    public ProjectionResponse reactivateProjection(Long projectionId) {
        Projection projection = findProjectionById(projectionId);

        if (projection.getProjectionStatus() == ProjectionStatus.ACTIVE) {
            log.debug("Projection format already active: id={}", projectionId);
            return projectionMapper.toResponse(projection);
        }

        projection.setProjectionStatus(ProjectionStatus.ACTIVE);
        Projection updated = projectionRepository.save(projection);
        projectionRepository.flush();
        log.info("Reactivated projection format: id={}, name={}", projectionId, projection.getProjectionName());
        return projectionMapper.toResponse(updated);
    }

    @Override
    @Transactional
    public void deleteProjection(Long projectionId) {
        Projection projection = findProjectionById(projectionId);

        if (movieProjectionRepository.existsByIdProjectionId(projectionId)) {
            throw new ProjectionDependencyConflictException("Cannot delete projection because existing records reference it");
        }

        try {
            projectionRepository.delete(projection);
            projectionRepository.flush();
            log.info("Deleted projection format: id={}", projectionId);
        } catch (DataIntegrityViolationException ex) {
            if (DatabaseConstraintUtils.isConstraintViolation(ex, "fk_movie_projection_projection", "fk_shows_projection")) {
                throw new ProjectionDependencyConflictException("Cannot delete projection because existing records reference it", ex);
            }
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsById(Long projectionId) {
        if (projectionId == null) {
            return false;
        }
        return projectionRepository.existsById(projectionId);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isProjectionActive(Long projectionId) {
        if (projectionId == null) {
            return false;
        }
        return projectionRepository.findById(projectionId)
                .map(p -> p.getProjectionStatus() == ProjectionStatus.ACTIVE)
                .orElse(false);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public ProjectionResponse lockProjectionForShare(Long projectionId) {
        if (projectionId == null) {
            throw new IllegalArgumentException("Projection ID cannot be null");
        }
        Projection projection = projectionRepository.findByIdForShare(projectionId)
                .orElseThrow(() -> new ProjectionNotFoundException(projectionId));
        return projectionMapper.toResponse(projection);
    }

    private Projection findProjectionById(Long projectionId) {
        return projectionRepository.findById(projectionId)
                .orElseThrow(() -> new ProjectionNotFoundException(projectionId));
    }

    private String normalizeProjectionName(String rawName) {
        if (rawName == null) {
            throw new IllegalArgumentException("Projection name cannot be null");
        }
        String trimmed = rawName.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("Projection name cannot be blank");
        }
        if (trimmed.length() > 100) {
            throw new IllegalArgumentException("Projection name cannot exceed 100 characters");
        }
        return trimmed.toUpperCase(Locale.ROOT);
    }
}
