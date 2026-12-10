package com.cineswift.show.internal.service;

import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.movie.api.dto.MovieReleaseResponse;
import com.cineswift.movie.api.dto.MovieResponse;
import com.cineswift.movie.api.exception.ProjectionNotFoundException;
import com.cineswift.movie.api.model.MovieReleaseStatus;
import com.cineswift.movie.api.model.MovieStatus;
import com.cineswift.movie.api.service.MovieProjectionService;
import com.cineswift.movie.api.service.MovieReleaseService;
import com.cineswift.movie.api.service.MovieService;
import com.cineswift.movie.api.service.ProjectionService;
import com.cineswift.notification.api.service.NotificationService;
import com.cineswift.schedule.api.dto.ScheduleResponse;
import com.cineswift.schedule.api.model.ScheduleStatus;
import com.cineswift.schedule.api.service.ScheduleService;
import com.cineswift.show.api.dto.CreateShowRequest;
import com.cineswift.show.api.dto.ShowResponse;
import com.cineswift.show.api.dto.UpdateShowRequest;
import com.cineswift.common.exception.ConflictException;
import com.cineswift.common.exception.ResourceNotFoundException;
import com.cineswift.show.api.exception.AuditoriumTheatreMismatchException;
import com.cineswift.show.api.exception.MovieReleaseNotScheduledException;
import com.cineswift.show.api.exception.ShowDateOutOfScheduleWindowException;
import com.cineswift.show.api.exception.ShowNotFoundException;
import com.cineswift.show.api.exception.ShowTimeConflictException;
import com.cineswift.show.api.exception.UnsupportedProjectionException;
import com.cineswift.show.api.model.ShowStatus;
import com.cineswift.show.api.service.ShowService;
import com.cineswift.show.internal.mapper.ShowMapper;
import com.cineswift.show.internal.model.Show;
import com.cineswift.show.internal.repository.ShowRepository;
import com.cineswift.theatre.api.dto.AuditoriumResponse;
import com.cineswift.theatre.api.dto.TheatreManagementResponse;
import com.cineswift.theatre.api.model.AuditoriumStatus;
import com.cineswift.theatre.api.model.TheatreStatus;
import com.cineswift.theatre.api.service.AuditoriumService;
import com.cineswift.theatre.api.service.TheatreService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import com.cineswift.show.api.spi.ShowConfigurationChange;
import com.cineswift.show.api.spi.ShowInventoryProvisioner;
import com.cineswift.show.api.spi.ShowModificationGuard;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class ShowServiceImpl implements ShowService {

    private final ShowRepository showRepository;
    private final ScheduleService scheduleService;
    private final TheatreService theatreService;
    private final AuditoriumService auditoriumService;
    private final MovieReleaseService movieReleaseService;
    private final MovieService movieService;
    private final ProjectionService projectionService;
    private final MovieProjectionService movieProjectionService;
    private final ShowMapper showMapper;
    private final ShowInventoryProvisioner showInventoryProvisioner;
    private final List<ShowModificationGuard> modificationGuards;
    private final Clock clock;
    private final ObjectProvider<BookingService> bookingServiceProvider;
    private final ObjectProvider<NotificationService> notificationServiceProvider;

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    private void refreshIfPresent(Object entity) {
        if (entityManager != null && entity != null) {
            try {
                entityManager.refresh(entity);
            } catch (Exception ignored) {
            }
        }
    }

    private record MovieReleaseKey(Long movieId, Long movieReleaseId) {}

    private record ShowInterval(LocalDateTime start, LocalDateTime end) {
        boolean overlaps(ShowInterval other) {
            return this.start.isBefore(other.end) && other.start.isBefore(this.end);
        }
    }

    @Override
    @Transactional
    public ShowResponse createShow(CreateShowRequest request, Long authenticatedUserId, boolean isAdmin) {
        if (request.getScheduleId() == null) {
            throw new IllegalArgumentException("Schedule ID is required");
        }

        ScheduleResponse schedule = scheduleService.getScheduleById(request.getScheduleId());
        theatreService.lockTheatreForShare(schedule.getTheatreId());
        scheduleService.lockScheduleForShare(request.getScheduleId());
        auditoriumService.lockAuditoriumForScheduling(request.getAuditoriumId());
        movieService.lockMovieForShare(request.getMovieId());
        movieReleaseService.lockMovieReleaseForShare(request.getMovieId(), request.getMovieReleaseId());
        projectionService.lockProjectionForShare(request.getProjectionId());

        MovieReleaseResponse movieRelease = validateShowConfiguration(
                request.getScheduleId(),
                request.getAuditoriumId(),
                request.getMovieId(),
                request.getMovieReleaseId(),
                request.getProjectionId(),
                null,
                ShowStatus.SCHEDULED,
                request.getShowDate(),
                authenticatedUserId,
                isAdmin
        );

        validateNoShowTimeConflict(
                null,
                request.getAuditoriumId(),
                request.getShowDate(),
                request.getShowStartTime(),
                movieRelease.getMovieDuration()
        );

        LocalDateTime currentDateTime = LocalDateTime.now(effectiveClock());
        LocalDateTime showStartDateTime = LocalDateTime.of(request.getShowDate(), request.getShowStartTime());
        if (!showStartDateTime.isAfter(currentDateTime)) {
            throw new IllegalArgumentException(String.format(
                    "Show start time (%s) must be in the future (current time: %s)",
                    showStartDateTime, currentDateTime));
        }

        Show show = Show.builder()
                .scheduleId(request.getScheduleId())
                .movieId(request.getMovieId())
                .movieReleaseId(request.getMovieReleaseId())
                .auditoriumId(request.getAuditoriumId())
                .projectionId(request.getProjectionId())
                .showDate(request.getShowDate())
                .showStartTime(request.getShowStartTime())
                .showStatus(ShowStatus.SCHEDULED)
                .build();

        Show saved = showRepository.save(show);
        showInventoryProvisioner.provisionInventoryForShow(saved.getShowId(), saved.getAuditoriumId());
        log.info("Created show id: {} for scheduleId: {}", saved.getShowId(), saved.getScheduleId());
        return showMapper.toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public ShowResponse getShowById(Long showId) {
        Show show = findShowById(showId);
        ScheduleResponse sched = scheduleService.getScheduleById(show.getScheduleId());
        if (!isCallerAdminOrScheduleOwner(sched.getTheatreId()) && !isShowPubliclyVisible(show, sched)) {
            throw new ShowNotFoundException(showId);
        }
        return showMapper.toResponse(show);
    }

    @Override
    @Transactional(readOnly = true)
    public ShowResponse getShowByIdForManagement(Long showId) {
        return showMapper.toResponse(findShowById(showId));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ShowResponse> findHistoricalShowById(Long showId) {
        if (showId == null) {
            return Optional.empty();
        }
        return showRepository.findById(showId).map(showMapper::toResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ShowResponse> getShowsBySchedule(Long scheduleId) {
        ScheduleResponse sched = scheduleService.getScheduleById(scheduleId);
        boolean privileged = isCallerAdminOrScheduleOwner(sched.getTheatreId());
        if (!privileged) {
            if (sched.getScheduleStatus() != ScheduleStatus.ACTIVE || !isTheatrePubliclyActive(sched.getTheatreId())) {
                return List.of();
            }
            List<Show> shows = showRepository.findByScheduleId(scheduleId).stream()
                    .filter(s -> isShowPubliclyVisible(s, sched))
                    .toList();
            return showMapper.toResponseList(shows);
        }
        return showMapper.toResponseList(showRepository.findByScheduleId(scheduleId));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ShowResponse> getShowsByScheduleForManagement(Long scheduleId) {
        scheduleService.getScheduleById(scheduleId);
        return showMapper.toResponseList(showRepository.findByScheduleId(scheduleId));
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsAnyShowForSchedule(Long scheduleId) {
        return scheduleId != null && showRepository.existsByScheduleId(scheduleId);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsShowForScheduleAndMovieRelease(Long scheduleId, Long movieId, Long movieReleaseId) {
        if (scheduleId == null || movieId == null || movieReleaseId == null) {
            return false;
        }
        return showRepository.existsByScheduleIdAndMovieIdAndMovieReleaseId(scheduleId, movieId, movieReleaseId);
    }

    @Override
    @Transactional
    public ShowResponse updateShow(
            Long showId, UpdateShowRequest request, Long authenticatedUserId, boolean isAdmin) {
        return updateShow(showId, request, null, authenticatedUserId, isAdmin);
    }

    @Override
    @Transactional
    public ShowResponse updateShow(
            Long showId, UpdateShowRequest request, Long expectedAuditoriumId, Long authenticatedUserId, boolean isAdmin) {
        Show existingShow = findShowById(showId);
        Long currentAudId = existingShow.getAuditoriumId();
        Long currentSchedId = existingShow.getScheduleId();
        Long currentMovieId = existingShow.getMovieId();
        Long currentReleaseId = existingShow.getMovieReleaseId();
        Long currentProjectionId = existingShow.getProjectionId();

        if (expectedAuditoriumId != null && !expectedAuditoriumId.equals(currentAudId)) {
            throw new ConflictException("Show auditorium was modified concurrently; please retry");
        }

        ScheduleResponse curSched = scheduleService.getScheduleById(currentSchedId);
        ScheduleResponse targetSched = scheduleService.getScheduleById(request.getScheduleId());

        List<Long> theatreIds = java.util.stream.Stream.of(curSched.getTheatreId(), targetSched.getTheatreId())
                .distinct().sorted().toList();
        for (Long tId : theatreIds) {
            theatreService.lockTheatreForShare(tId);
        }

        List<Long> schedIds = java.util.stream.Stream.of(currentSchedId, request.getScheduleId())
                .distinct().sorted().toList();
        for (Long sId : schedIds) {
            scheduleService.lockScheduleForShare(sId);
        }

        Long targetAudId = request.getAuditoriumId();
        List<Long> audIds = java.util.stream.Stream.of(currentAudId, targetAudId).distinct().sorted().toList();
        for (Long audId : audIds) {
            auditoriumService.lockAuditoriumForScheduling(audId);
        }

        List<Long> movieIds = java.util.stream.Stream.of(currentMovieId, request.getMovieId())
                .distinct().sorted().toList();
        for (Long mId : movieIds) {
            movieService.lockMovieForShare(mId);
        }

        record ReleaseLockKey(Long movieId, Long releaseId) implements Comparable<ReleaseLockKey> {
            @Override
            public int compareTo(ReleaseLockKey o) {
                int cmp = this.movieId.compareTo(o.movieId);
                return cmp != 0 ? cmp : this.releaseId.compareTo(o.releaseId);
            }
        }
        List<ReleaseLockKey> releaseKeys = java.util.stream.Stream.of(
                new ReleaseLockKey(currentMovieId, currentReleaseId),
                new ReleaseLockKey(request.getMovieId(), request.getMovieReleaseId())
        ).distinct().sorted().toList();
        for (ReleaseLockKey key : releaseKeys) {
            movieReleaseService.lockMovieReleaseForShare(key.movieId(), key.releaseId());
        }

        if (request.getShowStatus() == ShowStatus.SCHEDULED || !request.getProjectionId().equals(currentProjectionId)) {
            projectionService.lockProjectionForShare(request.getProjectionId());
        }

        Show show = findShowByIdForUpdate(showId);

        if (!show.getScheduleId().equals(currentSchedId) ||
            !show.getAuditoriumId().equals(currentAudId) ||
            !show.getMovieId().equals(currentMovieId) ||
            !show.getMovieReleaseId().equals(currentReleaseId) ||
            !show.getProjectionId().equals(currentProjectionId)) {
            throw new ConflictException("Show associations were modified concurrently under lock; please retry");
        }
        if (expectedAuditoriumId != null && !show.getAuditoriumId().equals(expectedAuditoriumId)) {
            throw new ConflictException("Show auditorium does not match expected auditorium under lock; please retry");
        }

        if (show.getShowStatus() == ShowStatus.CANCELLED) {
            throw new ConflictException("Cannot update show " + showId + " because it is CANCELLED");
        }
        if (show.getShowStatus() == ShowStatus.COMPLETED) {
            throw new ConflictException("Cannot update show " + showId + " because it is COMPLETED");
        }
        if (request.getShowStatus() == ShowStatus.CANCELLED) {
            throw new ConflictException("Cannot cancel show via update endpoint; use POST /api/shows/{showId}/cancel with a cancellation reason");
        }
        if (request.getShowStatus() == ShowStatus.COMPLETED) {
            throw new ConflictException("Cannot transition show to COMPLETED via update; completion is handled automatically");
        }

        boolean structuralChanged = !show.getScheduleId().equals(request.getScheduleId())
                || !show.getMovieId().equals(request.getMovieId())
                || !show.getMovieReleaseId().equals(request.getMovieReleaseId())
                || !show.getAuditoriumId().equals(request.getAuditoriumId())
                || !show.getProjectionId().equals(request.getProjectionId())
                || !show.getShowDate().equals(request.getShowDate())
                || !show.getShowStartTime().equals(request.getShowStartTime())
                || show.getShowStatus() != request.getShowStatus();

        if (modificationGuards != null && structuralChanged) {
            for (ShowModificationGuard guard : modificationGuards) {
                guard.checkShowModifiable(showId, ShowConfigurationChange.STRUCTURAL_UPDATE);
            }
        }

        // Revalidate the complete target configuration (ownership, dates, auditorium, format support)
        MovieReleaseResponse movieRelease = validateShowConfiguration(
                request.getScheduleId(),
                request.getAuditoriumId(),
                request.getMovieId(),
                request.getMovieReleaseId(),
                request.getProjectionId(),
                currentProjectionId,
                request.getShowStatus(),
                request.getShowDate(),
                authenticatedUserId,
                isAdmin
        );

        validateNoShowTimeConflict(
                showId,
                request.getAuditoriumId(),
                request.getShowDate(),
                request.getShowStartTime(),
                movieRelease.getMovieDuration()
        );

        LocalDateTime currentDateTime = LocalDateTime.now(effectiveClock());
        LocalDateTime showStartDateTime = LocalDateTime.of(request.getShowDate(), request.getShowStartTime());
        if (!showStartDateTime.isAfter(currentDateTime)) {
            throw new IllegalArgumentException(String.format(
                    "Show start time (%s) must be in the future (current time: %s)",
                    showStartDateTime, currentDateTime));
        }

        boolean auditoriumChanged = !show.getAuditoriumId().equals(request.getAuditoriumId());
        if (auditoriumChanged) {
            showInventoryProvisioner.rebuildInventoryForShow(showId, request.getAuditoriumId());
        }

        show.setScheduleId(request.getScheduleId());
        show.setMovieId(request.getMovieId());
        show.setMovieReleaseId(request.getMovieReleaseId());
        show.setAuditoriumId(request.getAuditoriumId());
        show.setProjectionId(request.getProjectionId());
        show.setShowDate(request.getShowDate());
        show.setShowStartTime(request.getShowStartTime());
        show.setShowStatus(request.getShowStatus());

        Show updated = showRepository.save(show);
        log.info("Updated show id: {}", showId);
        return showMapper.toResponse(updated);
    }

    @Override
    @Transactional
    public ShowResponse cancelShow(Long showId, Long authenticatedUserId, boolean isAdmin) {
        return cancelShow(showId, "Show cancelled", authenticatedUserId, isAdmin);
    }

    @Override
    @Transactional
    public ShowResponse cancelShow(Long showId, String cancellationReason, Long authenticatedUserId, boolean isAdmin) {
        String trimmedReason = validateCancellationReason(cancellationReason);

        Show show = findShowByIdForUpdate(showId);
        ScheduleResponse schedule = scheduleService.getScheduleById(show.getScheduleId());
        theatreService.getManagementTheatre(schedule.getTheatreId(), authenticatedUserId, isAdmin);

        Show saved = cancelSingleShowEntityInTx(show, trimmedReason);
        return showMapper.toResponse(saved);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void cancelScheduledShowsForScheduleInTx(Long scheduleId, String cancellationReason) {
        String trimmedReason = validateCancellationReason(cancellationReason);
        List<Show> scheduledShows = showRepository.findByScheduleIdAndShowStatusOrderByShowIdAscForUpdate(
                scheduleId, ShowStatus.SCHEDULED);
        for (Show show : scheduledShows) {
            if (show.getShowStatus() == ShowStatus.SCHEDULED) {
                cancelSingleShowEntityInTx(show, trimmedReason);
            }
        }
    }

    private Show cancelSingleShowEntityInTx(Show show, String trimmedReason) {
        Long showId = show.getShowId();
        if (show.getShowStatus() == ShowStatus.COMPLETED) {
            throw new ConflictException("Cannot cancel show " + showId + " because it is COMPLETED");
        }
        if (show.getShowStatus() == ShowStatus.CANCELLED) {
            return show;
        }

        BookingService bookingService = resolveProvider(bookingServiceProvider, BookingService.class);
        List<Long> activeBookingIdsToNotify = bookingService != null
                ? bookingService.getBookingsByShowId(showId).stream()
                        .filter(b -> b.getBookingStatus() == BookingStatus.CONFIRMED
                                || b.getBookingStatus() == BookingStatus.PENDING_PAYMENT)
                        .map(BookingResponse::getBookingId)
                        .toList()
                : List.of();

        if (modificationGuards != null) {
            for (ShowModificationGuard guard : modificationGuards) {
                guard.checkShowModifiable(showId, ShowConfigurationChange.CANCEL);
            }
            for (ShowModificationGuard guard : modificationGuards) {
                guard.handleShowCancelled(showId);
            }
        }

        List<BookingResponse> cancelledBookingsToNotify = (bookingService != null && !activeBookingIdsToNotify.isEmpty())
                ? bookingService.getBookingsByShowId(showId).stream()
                        .filter(b -> activeBookingIdsToNotify.contains(b.getBookingId()))
                        .toList()
                : List.of();

        show.setShowStatus(ShowStatus.CANCELLED);
        show.setCancellationReason(trimmedReason);
        Show saved = showRepository.save(show);
        log.info("Cancelled show id: {} with reason: {}", showId, trimmedReason);

        NotificationService notificationService = resolveProvider(notificationServiceProvider, NotificationService.class);
        if (TransactionSynchronizationManager.isSynchronizationActive()
                && (modificationGuards != null || (notificationService != null && !cancelledBookingsToNotify.isEmpty()))) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    if (modificationGuards != null) {
                        for (ShowModificationGuard guard : modificationGuards) {
                            try {
                                guard.onShowCancelled(showId);
                            } catch (Exception e) {
                                log.error("Error in onShowCancelled guard for show {}: {}", showId, e.getMessage());
                            }
                        }
                    }
                    if (notificationService != null) {
                        for (BookingResponse booking : cancelledBookingsToNotify) {
                            try {
                                notificationService.sendShowCancellationNotification(
                                        booking.getBookingId(),
                                        showId,
                                        booking.getBookingReference(),
                                        trimmedReason,
                                        booking.getPaymentStatus() != null ? booking.getPaymentStatus().name() : "NONE",
                                        booking.getRefundStatus() != null ? booking.getRefundStatus().name() : "NONE");
                            } catch (Exception e) {
                                log.error("Error recording cancellation notification for booking {} (show {}): {}",
                                        booking.getBookingId(), showId, e.getMessage());
                            }
                        }
                    }
                }
            });
        }

        return saved;
    }

    @Override
    @Transactional
    public void deleteShow(Long showId, Long authenticatedUserId, boolean isAdmin) {
        Show show = findShowByIdForUpdate(showId);
        ScheduleResponse schedule = scheduleService.getScheduleById(show.getScheduleId());
        theatreService.getManagementTheatre(schedule.getTheatreId(), authenticatedUserId, isAdmin);

        if (modificationGuards != null) {
            for (ShowModificationGuard guard : modificationGuards) {
                guard.checkShowModifiable(showId, ShowConfigurationChange.DELETE);
            }
        }

        showInventoryProvisioner.deprovisionInventoryForShow(showId);
        showRepository.delete(show);
        log.info("Deleted show id: {}", showId);

        if (modificationGuards != null && TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    for (ShowModificationGuard guard : modificationGuards) {
                        try {
                            guard.onShowCancelled(showId);
                        } catch (Exception e) {
                            log.error("Error in onShowCancelled guard for show {}: {}", showId, e.getMessage());
                        }
                    }
                }
            });
        }
    }

    private MovieReleaseResponse validateShowConfiguration(
            Long scheduleId,
            Long auditoriumId,
            Long movieId,
            Long movieReleaseId,
            Long projectionId,
            Long existingProjectionId,
            ShowStatus targetStatus,
            LocalDate showDate,
            Long authenticatedUserId,
            boolean isAdmin) {

        // 1. Target Schedule existence and status
        ScheduleResponse schedule = scheduleService.getScheduleById(scheduleId);
        if (schedule.getScheduleStatus() != ScheduleStatus.ACTIVE) {
            throw new ConflictException(String.format(
                    "Cannot schedule show for schedule %d with status: %s", scheduleId, schedule.getScheduleStatus()));
        }

        // 2. HOST ownership verification against target Schedule's theatre and Theatre must be ACTIVE
        TheatreManagementResponse theatre = theatreService.getManagementTheatre(schedule.getTheatreId(), authenticatedUserId, isAdmin);
        if (theatre != null && theatre.getTheatreStatus() != null && theatre.getTheatreStatus() != TheatreStatus.ACTIVE) {
            throw new ConflictException("Cannot schedule show for inactive theatre: " + schedule.getTheatreId());
        }

        // 3. Auditorium exists, belongs to the target Schedule's theatre, and is ACTIVE
        AuditoriumResponse auditorium = auditoriumService.getAuditorium(auditoriumId);
        if (!auditorium.getTheatreId().equals(schedule.getTheatreId())) {
            throw new AuditoriumTheatreMismatchException(auditoriumId, auditorium.getTheatreId(), schedule.getTheatreId());
        }
        if (auditorium.getAuditoriumStatus() != null && auditorium.getAuditoriumStatus() != AuditoriumStatus.ACTIVE) {
            throw new ConflictException("Cannot schedule show for inactive auditorium: " + auditoriumId);
        }

        // 4. Exact MovieRelease exists and both parent Movie and Release are ACTIVE
        MovieResponse movie = movieService.getMovieById(movieId);
        if (movie.getMovieStatus() != MovieStatus.ACTIVE) {
            throw new ConflictException("Cannot schedule show for inactive movie: " + movieId);
        }

        MovieReleaseResponse release = movieReleaseService.getMovieRelease(movieId, movieReleaseId);
        if (release.getReleaseStatus() != MovieReleaseStatus.ACTIVE) {
            throw new ConflictException("Cannot schedule show for inactive movie release: (" + movieId + ", " + movieReleaseId + ")");
        }

        // 5. MovieRelease is programmed in target Schedule
        if (!scheduleService.isMovieReleaseScheduled(scheduleId, movieId, movieReleaseId)) {
            throw new MovieReleaseNotScheduledException(movieId, movieReleaseId, scheduleId);
        }

        // 6. Explicit & Deterministic Projection order: existsById -> 404, supports format -> 400, active status -> 409
        if (!projectionService.existsById(projectionId)) {
            throw new ProjectionNotFoundException(projectionId);
        }
        if (!movieProjectionService.isProjectionSupportedByMovie(movieId, projectionId)) {
            throw new UnsupportedProjectionException(movieId, projectionId);
        }
        if (targetStatus == ShowStatus.SCHEDULED || !projectionId.equals(existingProjectionId)) {
            if (!projectionService.isProjectionActive(projectionId)) {
                throw new ConflictException("Cannot schedule show with inactive projection: " + projectionId);
            }
        }

        // 7. Show date within target schedule [fromDate, toDate]
        if (showDate.isBefore(schedule.getFromDate()) || showDate.isAfter(schedule.getToDate())) {
            throw new ShowDateOutOfScheduleWindowException(showDate, schedule.getFromDate(), schedule.getToDate());
        }

        if (release.getMovieDuration() == null || release.getMovieDuration() <= 0) {
            throw new IllegalStateException("Movie release duration must be positive");
        }

        return release;
    }

    private void validateNoShowTimeConflict(
            Long currentShowIdToExclude,
            Long auditoriumId,
            LocalDate showDate,
            LocalTime showStartTime,
            int candidateDurationMinutes) {

        ShowInterval candidateInterval = calculateInterval(showDate, showStartTime, candidateDurationMinutes);

        LocalDate fromDate = showDate.minusDays(1);
        LocalDate toDate = candidateInterval.end().toLocalDate();

        List<Show> existingShows = showRepository.findByAuditoriumIdAndShowStatusNotAndShowDateBetween(
                auditoriumId,
                ShowStatus.CANCELLED,
                fromDate,
                toDate
        );

        Map<MovieReleaseKey, Integer> durationCache = new HashMap<>();

        for (Show existingShow : existingShows) {
            if (currentShowIdToExclude != null && currentShowIdToExclude.equals(existingShow.getShowId())) {
                continue;
            }
            if (existingShow.getShowStatus() == ShowStatus.CANCELLED
                    || existingShow.getShowStatus() == ShowStatus.COMPLETED) {
                continue;
            }

            int existingDuration = getMovieDuration(existingShow.getMovieId(), existingShow.getMovieReleaseId(), durationCache);
            ShowInterval existingInterval = calculateInterval(existingShow.getShowDate(), existingShow.getShowStartTime(), existingDuration);

            if (candidateInterval.overlaps(existingInterval)) {
                log.warn("Show time conflict detected in auditorium {}: candidate [{} - {}] overlaps existing show {} [{} - {}]",
                        auditoriumId, candidateInterval.start(), candidateInterval.end(),
                        existingShow.getShowId(), existingInterval.start(), existingInterval.end());
                throw new ShowTimeConflictException(String.format(
                        "Show time conflicts with an existing show (id: %d) in auditorium with id %d on %s",
                        existingShow.getShowId(), auditoriumId, showDate));
            }
        }
    }

    private ShowInterval calculateInterval(LocalDate showDate, LocalTime showStartTime, int durationMinutes) {
        LocalDateTime start = LocalDateTime.of(showDate, showStartTime);
        LocalDateTime end = start.plusMinutes(durationMinutes);
        return new ShowInterval(start, end);
    }

    private int getMovieDuration(Long movieId, Long movieReleaseId, Map<MovieReleaseKey, Integer> cache) {
        MovieReleaseKey key = new MovieReleaseKey(movieId, movieReleaseId);
        return cache.computeIfAbsent(key, k -> {
            MovieReleaseResponse release = movieReleaseService.getMovieRelease(movieId, movieReleaseId);
            if (release == null || release.getMovieDuration() == null || release.getMovieDuration() <= 0) {
                throw new IllegalStateException("Movie release duration must be positive");
            }
            return release.getMovieDuration();
        });
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public ShowResponse lockShowForConfigurationUpdate(Long showId) {
        Show show = showRepository.findAndLockByIdForUpdate(showId)
                .orElseThrow(() -> new ShowNotFoundException(showId));
        refreshIfPresent(show);
        return showMapper.toResponse(show);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public ShowResponse lockShowForCancellation(Long showId) {
        Show show = showRepository.findAndLockByIdForUpdate(showId)
                .orElseThrow(() -> new ShowNotFoundException(showId));
        refreshIfPresent(show);
        return showMapper.toResponse(show);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public ShowResponse lockShowForHoldAcquisition(Long showId) {
        Show show = showRepository.findAndLockByIdForShare(showId)
                .orElseThrow(() -> new ShowNotFoundException(showId));
        refreshIfPresent(show);
        return showMapper.toResponse(show);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public ShowResponse lockShowForBooking(Long showId) {
        Show show = showRepository.findAndLockByIdForShare(showId)
                .orElseThrow(() -> new ShowNotFoundException(showId));
        refreshIfPresent(show);
        return showMapper.toResponse(show);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public ShowResponse lockShowForPricing(Long showId) {
        Show show = showRepository.findAndLockByIdForUpdate(showId)
                .orElseThrow(() -> new ShowNotFoundException(showId));
        refreshIfPresent(show);
        return showMapper.toResponse(show);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Long> findShowIdsByAuditoriumIds(List<Long> auditoriumIds) {
        if (auditoriumIds == null || auditoriumIds.isEmpty()) {
            return List.of();
        }
        return showRepository.findShowIdsByAuditoriumIds(auditoriumIds);
    }

    private Show findShowById(Long showId) {
        return showRepository.findById(showId)
                .orElseThrow(() -> new ShowNotFoundException(showId));
    }

    private Show findShowByIdForUpdate(Long showId) {
        Show show = showRepository.findAndLockByIdForUpdate(showId)
                .or(() -> showRepository.findById(showId))
                .orElseThrow(() -> new ShowNotFoundException(showId));
        refreshIfPresent(show);
        return show;
    }

    private <T> T resolveProvider(ObjectProvider<T> provider, Class<T> type) {
        if (provider == null) {
            return null;
        }
        ObjectProvider<?> raw = provider;
        Object bean = raw.getIfAvailable();
        return type.isInstance(bean) ? type.cast(bean) : null;
    }

    private Clock effectiveClock() {
        return clock != null ? clock : Clock.system(java.time.ZoneId.of("Asia/Kolkata"));
    }

    private String validateCancellationReason(String cancellationReason) {
        if (cancellationReason == null || cancellationReason.trim().isEmpty()) {
            throw new IllegalArgumentException("cancellationReason is required");
        }
        String trimmed = cancellationReason.trim();
        if (trimmed.length() > 500) {
            throw new IllegalArgumentException("cancellationReason must not exceed 500 characters");
        }
        return trimmed;
    }

    private boolean isCallerAdminOrScheduleOwner(Long theatreId) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            return false;
        }
        if (isCallerAdmin()) {
            return true;
        }
        if (auth.getPrincipal() instanceof Jwt jwt) {
            String role = jwt.getClaimAsString("role");
            if ("ADMIN".equals(role)) {
                return true;
            }
            if ("HOST".equals(role) && jwt.getSubject() != null) {
                try {
                    Long callerUserId = Long.valueOf(jwt.getSubject());
                    theatreService.getManagementTheatre(theatreId, callerUserId, false);
                    return true;
                } catch (RuntimeException ignored) {
                    return false;
                }
            }
        }
        return false;
    }

    private boolean isTheatrePubliclyActive(Long theatreId) {
        try {
            theatreService.getPublicTheatre(theatreId);
            return true;
        } catch (ResourceNotFoundException ex) {
            return false;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private boolean isShowPubliclyVisible(Show show, ScheduleResponse sched) {
        if (show.getShowStatus() != ShowStatus.SCHEDULED) {
            return false;
        }
        if (sched == null || sched.getScheduleStatus() != ScheduleStatus.ACTIVE) {
            return false;
        }
        if (!isTheatrePubliclyActive(sched.getTheatreId())) {
            return false;
        }
        try {
            AuditoriumResponse aud = auditoriumService.getAuditorium(show.getAuditoriumId());
            if (aud != null && aud.getAuditoriumStatus() != null && aud.getAuditoriumStatus() != AuditoriumStatus.ACTIVE) {
                return false;
            }
            MovieResponse movie = movieService.getMovieById(show.getMovieId());
            if (movie != null && movie.getMovieStatus() != null && movie.getMovieStatus() != MovieStatus.ACTIVE) {
                return false;
            }
            MovieReleaseResponse release = movieReleaseService.getMovieRelease(show.getMovieId(), show.getMovieReleaseId());
            if (release != null && release.getReleaseStatus() != null && release.getReleaseStatus() != MovieReleaseStatus.ACTIVE) {
                return false;
            }
            return projectionService.isProjectionActive(show.getProjectionId());
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private boolean isCallerAdmin() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) {
            return false;
        }
        return auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()) || "ADMIN".equals(a.getAuthority()));
    }
}

