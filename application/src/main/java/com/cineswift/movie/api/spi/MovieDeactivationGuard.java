package com.cineswift.movie.api.spi;

public interface MovieDeactivationGuard {

    /**
     * Validates whether the specified movie can be deactivated.
     * Must throw ConflictException if deactivation is blocked by active business state (e.g. SCHEDULED shows).
     *
     * @param movieId the movie ID
     */
    void validateCanDeactivateMovie(Long movieId);

    /**
     * Validates whether the specified movie release can be deactivated.
     * Must throw ConflictException if deactivation is blocked by active business state (e.g. SCHEDULED shows).
     *
     * @param movieId the parent movie ID
     * @param movieReleaseId the movie release ID
     */
    void validateCanDeactivateRelease(Long movieId, Long movieReleaseId);
}

