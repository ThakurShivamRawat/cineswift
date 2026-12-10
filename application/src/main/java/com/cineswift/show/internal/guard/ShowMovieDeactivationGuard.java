package com.cineswift.show.internal.guard;

import com.cineswift.booking.api.service.BookingService;
import com.cineswift.movie.api.exception.MovieDependencyConflictException;
import com.cineswift.movie.api.exception.MovieReleaseDependencyConflictException;
import com.cineswift.movie.api.spi.MovieDeactivationGuard;
import com.cineswift.show.api.model.ShowStatus;
import com.cineswift.show.internal.repository.ShowRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class ShowMovieDeactivationGuard implements MovieDeactivationGuard {

    private final ShowRepository showRepository;
    private final ObjectProvider<BookingService> bookingServiceProvider;

    @Override
    public void validateCanDeactivateMovie(Long movieId) {
        if (movieId == null) {
            return;
        }

        boolean hasScheduledShows = showRepository.existsByMovieIdAndShowStatus(movieId, ShowStatus.SCHEDULED);
        if (hasScheduledShows) {
            log.warn("Manual deactivation blocked for movie {}: active SCHEDULED shows exist for this movie", movieId);
            throw new MovieDependencyConflictException("Cannot deactivate movie " + movieId + ": scheduled shows exist for this movie");
        }

        BookingService bookingService = bookingServiceProvider != null ? bookingServiceProvider.getIfAvailable() : null;
        if (bookingService != null && bookingService.hasBlockingBookingsForMovie(movieId)) {
            log.warn("Manual deactivation blocked for movie {}: PENDING_PAYMENT or CONFIRMED bookings exist for this movie", movieId);
            throw new MovieDependencyConflictException("Cannot deactivate movie " + movieId + ": active bookings exist for this movie");
        }
    }

    @Override
    public void validateCanDeactivateRelease(Long movieId, Long movieReleaseId) {
        if (movieId == null || movieReleaseId == null) {
            return;
        }

        boolean hasScheduledShows = showRepository.existsByMovieIdAndMovieReleaseIdAndShowStatus(
                movieId, movieReleaseId, ShowStatus.SCHEDULED);
        if (hasScheduledShows) {
            log.warn("Manual deactivation blocked for movie release ({}, {}): active SCHEDULED shows exist for this release",
                    movieId, movieReleaseId);
            throw new MovieReleaseDependencyConflictException(
                    "Cannot deactivate movie release (" + movieId + ", " + movieReleaseId + "): scheduled shows exist for this release");
        }

        BookingService bookingService = bookingServiceProvider != null ? bookingServiceProvider.getIfAvailable() : null;
        if (bookingService != null && bookingService.hasBlockingBookingsForMovieRelease(movieId, movieReleaseId)) {
            log.warn("Manual deactivation blocked for movie release ({}, {}): PENDING_PAYMENT or CONFIRMED bookings exist for this release",
                    movieId, movieReleaseId);
            throw new MovieReleaseDependencyConflictException(
                    "Cannot deactivate movie release (" + movieId + ", " + movieReleaseId + "): active bookings exist for this release");
        }
    }
}

