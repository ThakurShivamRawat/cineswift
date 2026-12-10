package com.cineswift.movie.api.spi;

public interface ProjectionDeactivationGuard {

    /**
     * Validates whether the specified projection format can be deactivated.
     * Must throw ConflictException if deactivation is blocked by active scheduling (SCHEDULED shows).
     *
     * @param projectionId the projection format ID
     */
    void validateCanDeactivateProjection(Long projectionId);
}

