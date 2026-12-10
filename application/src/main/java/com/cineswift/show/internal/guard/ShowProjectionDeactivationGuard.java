package com.cineswift.show.internal.guard;

import com.cineswift.movie.api.exception.ProjectionDependencyConflictException;
import com.cineswift.movie.api.spi.ProjectionDeactivationGuard;
import com.cineswift.show.api.model.ShowStatus;
import com.cineswift.show.internal.repository.ShowRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class ShowProjectionDeactivationGuard implements ProjectionDeactivationGuard {

    private final ShowRepository showRepository;

    @Override
    public void validateCanDeactivateProjection(Long projectionId) {
        if (projectionId == null) {
            return;
        }

        boolean hasScheduledShows = showRepository.existsByProjectionIdAndShowStatus(projectionId, ShowStatus.SCHEDULED);
        if (hasScheduledShows) {
            log.warn("Manual deactivation blocked for projection {}: active SCHEDULED shows exist for this projection", projectionId);
            throw new ProjectionDependencyConflictException(
                    "Cannot deactivate projection " + projectionId + ": scheduled shows exist for this projection format");
        }
    }
}

