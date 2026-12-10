package com.cineswift.schedule.internal.service;

import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.common.exception.ConflictException;
import com.cineswift.common.util.DatabaseConstraintUtils;
import com.cineswift.movie.api.dto.MovieReleaseResponse;
import com.cineswift.movie.api.dto.MovieResponse;
import com.cineswift.movie.api.model.MovieReleaseStatus;
import com.cineswift.movie.api.model.MovieStatus;
import com.cineswift.movie.api.service.MovieReleaseService;
import com.cineswift.movie.api.service.MovieService;
import com.cineswift.notification.api.service.NotificationService;
import com.cineswift.schedule.api.dto.AddMovieReleaseToScheduleRequest;
import com.cineswift.schedule.api.dto.CreateScheduleRequest;
import com.cineswift.schedule.api.dto.DeactivateScheduleRequest;
import com.cineswift.schedule.api.dto.ScheduleMovieReleaseReference;
import com.cineswift.schedule.api.dto.ScheduleResponse;
import com.cineswift.schedule.api.dto.UpdateScheduleRequest;
import com.cineswift.schedule.api.exception.DuplicateScheduleException;
import com.cineswift.schedule.api.exception.DuplicateScheduleMovieReleaseException;
import com.cineswift.schedule.api.exception.ScheduleDependencyConflictException;
import com.cineswift.schedule.api.exception.ScheduleMovieReleaseNotFoundException;
import com.cineswift.schedule.api.exception.ScheduleNotFoundException;
import com.cineswift.schedule.api.model.ScheduleDeactivationMode;
import com.cineswift.schedule.api.model.ScheduleStatus;
import com.cineswift.schedule.api.service.ScheduleService;
import com.cineswift.schedule.internal.mapper.ScheduleMapper;
import com.cineswift.schedule.internal.model.Schedule;
import com.cineswift.schedule.internal.model.ScheduleMovieRelease;
import com.cineswift.schedule.internal.model.ScheduleMovieReleaseId;
import com.cineswift.schedule.internal.repository.ScheduleMovieReleaseRepository;
import com.cineswift.schedule.internal.repository.ScheduleRepository;
import com.cineswift.show.api.dto.ShowResponse;
import com.cineswift.show.api.service.ShowService;
import com.cineswift.theatre.api.dto.TheatreManagementResponse;
import com.cineswift.theatre.api.exception.TheatreAccessDeniedException;
import com.cineswift.theatre.api.model.TheatreStatus;
import com.cineswift.theatre.api.service.TheatreService;
import com.cineswift.user.api.dto.UserResponse;
import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
import com.cineswift.user.api.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class ScheduleServiceImpl implements ScheduleService {

    private final ScheduleRepository scheduleRepository;
    private final ScheduleMovieReleaseRepository scheduleMovieReleaseRepository;
    private final TheatreService theatreService;
    private final MovieReleaseService movieReleaseService;
    private final ScheduleMapper scheduleMapper;
    private final ObjectProvider<ShowService> showServiceProvider;
    private final UserService userService;
    private final Clock clock;
    private final ObjectProvider<BookingService> bookingServiceProvider;
    private final ObjectProvider<NotificationService> notificationServiceProvider;
    private final ObjectProvider<MovieService> movieServiceProvider;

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

    @Override
    @Transactional
    public ScheduleResponse createSchedule(CreateScheduleRequest request, Long authenticatedUserId, boolean isAdmin) {
        validateScheduleDates(request.getFromDate(), request.getToDate(), request.getBookingStartDate());
        LocalDate today = currentDate();
        if (request.getToDate().isBefore(today)) {
            throw new IllegalArgumentException(String.format(
                    "Schedule toDate (%s) cannot be before current date (%s)", request.getToDate(), today));
        }

        TheatreManagementResponse lockedTheatre = theatreService.lockTheatreForUpdate(request.getTheatreId());
        theatreService.getManagementTheatre(request.getTheatreId(), authenticatedUserId, isAdmin);
        validateActiveTheatreAndHost(lockedTheatre, request.getTheatreId());

        if (scheduleRepository.existsByTheatreIdAndFromDateAndToDate(
                request.getTheatreId(), request.getFromDate(), request.getToDate())
                || scheduleRepository.existsOverlappingSchedule(
                        request.getTheatreId(), request.getFromDate(), request.getToDate())) {
            throw new DuplicateScheduleException(request.getTheatreId(), request.getFromDate(), request.getToDate());
        }

        Schedule schedule = Schedule.builder()
                .theatreId(request.getTheatreId())
                .fromDate(request.getFromDate())
                .toDate(request.getToDate())
                .bookingStartDate(request.getBookingStartDate())
                .scheduleStatus(ScheduleStatus.DRAFT)
                .build();

        try {
            Schedule saved = scheduleRepository.save(schedule);
            scheduleRepository.flush();
            log.info("Created schedule id: {} for theatreId: {}", saved.getScheduleId(), saved.getTheatreId());
            return scheduleMapper.toResponse(saved);
        } catch (DataIntegrityViolationException ex) {
            if (DatabaseConstraintUtils.isConstraintViolation(
                    ex, "uk_schedules_theatre_dates", "excl_schedules_theatre_daterange")) {
                throw new DuplicateScheduleException(request.getTheatreId(), request.getFromDate(), request.getToDate());
            }
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public ScheduleResponse getScheduleById(Long scheduleId) {
        Schedule schedule = findScheduleById(scheduleId);
        return scheduleMapper.toResponse(schedule);
    }

    @Override
    @Transactional(readOnly = true)
    public ScheduleResponse getVisibleScheduleById(Long scheduleId) {
        Schedule schedule = findScheduleForCallerVisibility(scheduleId);
        return scheduleMapper.toResponse(schedule);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ScheduleResponse> getSchedulesByTheatre(Long theatreId) {
        if (canAccessManagementTheatre(theatreId)) {
            return scheduleMapper.toResponseList(scheduleRepository.findByTheatreId(theatreId));
        }
        theatreService.getPublicTheatre(theatreId);
        return scheduleMapper.toResponseList(
                scheduleRepository.findByTheatreIdAndScheduleStatus(theatreId, ScheduleStatus.ACTIVE));
    }

    private Schedule findScheduleForCallerVisibility(Long scheduleId) {
        Schedule schedule = findScheduleById(scheduleId);
        if (!canAccessManagementTheatre(schedule.getTheatreId())) {
            theatreService.getPublicTheatre(schedule.getTheatreId());
            if (schedule.getScheduleStatus() != ScheduleStatus.ACTIVE) {
                throw new ScheduleNotFoundException(scheduleId);
            }
        }
        return schedule;
    }

    private boolean canAccessManagementTheatre(Long theatreId) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            return false;
        }
        if (isCallerAdmin(auth)) {
            theatreService.getManagementTheatre(theatreId, extractCallerUserId(auth), true);
            return true;
        }
        if (auth.getPrincipal() instanceof Jwt jwt
                && "HOST".equals(jwt.getClaimAsString("role"))
                && jwt.getSubject() != null) {
            try {
                Long callerUserId = Long.valueOf(jwt.getSubject());
                theatreService.getManagementTheatre(theatreId, callerUserId, false);
                return true;
            } catch (TheatreAccessDeniedException | NumberFormatException ignored) {
                return false;
            }
        }
        return false;
    }

    private boolean isCallerAdmin(Authentication auth) {
        boolean hasAdminAuthority = auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()) || "ADMIN".equals(a.getAuthority()));
        if (hasAdminAuthority) {
            return true;
        }
        return auth.getPrincipal() instanceof Jwt jwt && "ADMIN".equals(jwt.getClaimAsString("role"));
    }

    private Long extractCallerUserId(Authentication auth) {
        if (auth.getPrincipal() instanceof Jwt jwt && jwt.getSubject() != null) {
            try {
                return Long.valueOf(jwt.getSubject());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    @Override
    @Transactional
    public ScheduleResponse updateSchedule(Long scheduleId, UpdateScheduleRequest request, Long authenticatedUserId, boolean isAdmin) {
        Schedule existing = findScheduleById(scheduleId);
        Long theatreId = existing.getTheatreId();
        boolean requestedDatesChanged = (request.getFromDate() != null && !request.getFromDate().equals(existing.getFromDate()))
                || (request.getToDate() != null && !request.getToDate().equals(existing.getToDate()));
        if (requestedDatesChanged) {
            theatreService.lockTheatreForUpdate(theatreId);
        } else {
            theatreService.lockTheatreForShare(theatreId);
        }
        Schedule schedule = scheduleRepository.findByIdForUpdate(scheduleId)
                .or(() -> scheduleRepository.findById(scheduleId))
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
        theatreService.getManagementTheatre(schedule.getTheatreId(), authenticatedUserId, isAdmin);

        if (schedule.getScheduleStatus() == ScheduleStatus.EXPIRED) {
            throw new ConflictException("Cannot modify an EXPIRED schedule");
        }
        if (request.getScheduleStatus() != null && request.getScheduleStatus() != schedule.getScheduleStatus()) {
            throw new ConflictException("Schedule status cannot be changed via update; use the lifecycle endpoints instead");
        }

        LocalDate effectiveFromDate = request.getFromDate() != null ? request.getFromDate() : schedule.getFromDate();
        LocalDate effectiveToDate = request.getToDate() != null ? request.getToDate() : schedule.getToDate();
        LocalDate effectiveBookingStartDate = request.getBookingStartDate() != null ? request.getBookingStartDate() : schedule.getBookingStartDate();

        validateScheduleDates(effectiveFromDate, effectiveToDate, effectiveBookingStartDate);

        boolean datesChanged = !effectiveFromDate.equals(schedule.getFromDate()) || !effectiveToDate.equals(schedule.getToDate());
        boolean bookingStartChanged = !effectiveBookingStartDate.equals(schedule.getBookingStartDate());

        BookingService bs = bookingService();
        boolean hasCustomerActivity = bs != null && bs.hasCustomerActivityForSchedule(scheduleId);
        LocalDate today = currentDate();

        if (datesChanged) {
            if (hasCustomerActivity) {
                throw new ConflictException("Cannot change schedule dates after customer holds or bookings exist");
            }
            if (effectiveToDate.isBefore(today)) {
                throw new IllegalArgumentException(String.format(
                        "Schedule toDate (%s) cannot be before current date (%s)", effectiveToDate, today));
            }
            Optional<Schedule> duplicate = scheduleRepository.findByTheatreIdAndFromDateAndToDate(
                    schedule.getTheatreId(), effectiveFromDate, effectiveToDate);
            if (duplicate.isPresent() && !duplicate.get().getScheduleId().equals(scheduleId)) {
                throw new DuplicateScheduleException(schedule.getTheatreId(), effectiveFromDate, effectiveToDate);
            }
            if (scheduleRepository.existsOverlappingScheduleExcluding(
                    schedule.getTheatreId(), scheduleId, effectiveFromDate, effectiveToDate)) {
                throw new DuplicateScheduleException(schedule.getTheatreId(), effectiveFromDate, effectiveToDate);
            }
            ShowService showService = showService();
            if (showService != null) {
                List<ShowResponse> existingShows = showService.getShowsByScheduleForManagement(scheduleId);
                boolean hasShowOutsideWindow = existingShows.stream()
                        .anyMatch(s -> s.getShowDate().isBefore(effectiveFromDate) || s.getShowDate().isAfter(effectiveToDate));
                if (hasShowOutsideWindow) {
                    throw new ScheduleDependencyConflictException(String.format(
                            "Cannot update schedule %d: existing shows fall outside the new window [%s, %s]",
                            scheduleId, effectiveFromDate, effectiveToDate));
                }
            }
        }

        if (bookingStartChanged) {
            if (!today.isBefore(schedule.getBookingStartDate()) || hasCustomerActivity) {
                throw new ConflictException("Cannot modify bookingStartDate once booking has opened or customer activity exists");
            }
        }

        schedule.setFromDate(effectiveFromDate);
        schedule.setToDate(effectiveToDate);
        schedule.setBookingStartDate(effectiveBookingStartDate);

        try {
            Schedule updated = scheduleRepository.save(schedule);
            scheduleRepository.flush();
            log.info("Updated schedule id: {}", scheduleId);
            return scheduleMapper.toResponse(updated);
        } catch (DataIntegrityViolationException ex) {
            if (DatabaseConstraintUtils.isConstraintViolation(
                    ex, "uk_schedules_theatre_dates", "excl_schedules_theatre_daterange")) {
                throw new DuplicateScheduleException(schedule.getTheatreId(), effectiveFromDate, effectiveToDate);
            }
            throw ex;
        }
    }

    @Override
    @Transactional
    public ScheduleResponse publishSchedule(Long scheduleId, Long authenticatedUserId, boolean isAdmin) {
        Schedule existing = findScheduleById(scheduleId);
        Long theatreId = existing.getTheatreId();

        TheatreManagementResponse lockedTheatre = theatreService.lockTheatreForShare(theatreId);
        theatreService.getManagementTheatre(theatreId, authenticatedUserId, isAdmin);
        if (lockedTheatre != null) {
            if (!isAdmin && !lockedTheatre.getOwnerUserId().equals(authenticatedUserId)) {
                throw new TheatreAccessDeniedException(String.format(
                        "User %d does not have ownership permission for theatre %d",
                        authenticatedUserId, theatreId));
            }
            validateActiveTheatreAndHost(lockedTheatre, theatreId);
        }

        Schedule schedule = scheduleRepository.findByIdForUpdate(scheduleId)
                .or(() -> scheduleRepository.findById(scheduleId))
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));

        if (!schedule.getTheatreId().equals(theatreId)) {
            throw new ConflictException("Schedule theatre association was modified concurrently; please retry");
        }
        if (schedule.getScheduleStatus() != ScheduleStatus.DRAFT) {
            throw new ConflictException("Cannot publish schedule " + scheduleId + " with status: " + schedule.getScheduleStatus());
        }

        List<ScheduleMovieRelease> associations = scheduleMovieReleaseRepository.findByIdScheduleId(scheduleId);
        boolean hasActiveMovieRelease = false;
        MovieService ms = movieService();
        for (ScheduleMovieRelease link : associations) {
            Long movieId = link.getId().getMovieId();
            Long releaseId = link.getId().getMovieReleaseId();
            boolean movieActive = true;
            if (ms != null) {
                MovieResponse movie = ms.getMovieById(movieId);
                movieActive = movie == null || movie.getMovieStatus() == null || movie.getMovieStatus() == MovieStatus.ACTIVE;
            }
            MovieReleaseResponse release = movieReleaseService.getMovieRelease(movieId, releaseId, true);
            boolean releaseActive = release == null || release.getReleaseStatus() == null
                    || release.getReleaseStatus() == MovieReleaseStatus.ACTIVE;
            if (movieActive && releaseActive) {
                hasActiveMovieRelease = true;
                break;
            }
        }
        if (!hasActiveMovieRelease) {
            throw new ConflictException(
                    "Cannot publish schedule " + scheduleId + ": schedule must contain at least one active movie release");
        }

        schedule.setScheduleStatus(ScheduleStatus.ACTIVE);
        Schedule saved = scheduleRepository.save(schedule);
        log.info("User {} (admin={}) published schedule id: {} for theatre id: {}",
                authenticatedUserId, isAdmin, scheduleId, theatreId);
        return scheduleMapper.toResponse(saved);
    }

    @Override
    @Transactional
    public ScheduleResponse deactivateSchedule(
            Long scheduleId, DeactivateScheduleRequest request, Long authenticatedUserId, boolean isAdmin) {
        if (request == null || request.getMode() == null) {
            throw new IllegalArgumentException("Deactivation mode is required");
        }
        String trimmedReason = null;
        if (request.getMode() == ScheduleDeactivationMode.CANCEL_ALL_SHOWS) {
            if (request.getCancellationReason() == null || request.getCancellationReason().trim().isEmpty()) {
                throw new IllegalArgumentException("cancellationReason is required for CANCEL_ALL_SHOWS");
            }
            trimmedReason = request.getCancellationReason().trim();
            if (trimmedReason.length() > 500) {
                throw new IllegalArgumentException("cancellationReason must not exceed 500 characters");
            }
        }

        Schedule existing = findScheduleById(scheduleId);
        Long theatreId = existing.getTheatreId();

        TheatreManagementResponse lockedTheatre = theatreService.lockTheatreForUpdate(theatreId);
        theatreService.getManagementTheatre(theatreId, authenticatedUserId, isAdmin);
        if (lockedTheatre != null && !isAdmin && !lockedTheatre.getOwnerUserId().equals(authenticatedUserId)) {
            throw new TheatreAccessDeniedException(String.format(
                    "User %d does not have ownership permission for theatre %d",
                    authenticatedUserId, theatreId));
        }

        Schedule schedule = scheduleRepository.findByIdForUpdate(scheduleId)
                .or(() -> scheduleRepository.findById(scheduleId))
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));

        if (!schedule.getTheatreId().equals(theatreId)) {
            throw new ConflictException("Schedule theatre association was modified concurrently; please retry");
        }
        if (schedule.getScheduleStatus() == ScheduleStatus.DRAFT) {
            throw new ConflictException("Cannot deactivate a DRAFT schedule");
        }
        if (schedule.getScheduleStatus() == ScheduleStatus.EXPIRED) {
            throw new ConflictException("Cannot deactivate an EXPIRED schedule");
        }

        if (request.getMode() == ScheduleDeactivationMode.MAINTENANCE) {
            if (schedule.getScheduleStatus() == ScheduleStatus.INACTIVE) {
                return scheduleMapper.toResponse(schedule);
            }
            schedule.setScheduleStatus(ScheduleStatus.INACTIVE);
            Schedule saved = scheduleRepository.save(schedule);

            BookingService bs = bookingService();
            NotificationService ns = notificationService();
            List<BookingResponse> confirmedBookings = bs != null
                    ? bs.getConfirmedBookingsForSchedule(scheduleId)
                    : List.of();
            if (ns != null && !confirmedBookings.isEmpty() && TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        for (BookingResponse booking : confirmedBookings) {
                            try {
                                ns.sendScheduleMaintenanceNotification(
                                        booking.getBookingId(), scheduleId, booking.getBookingReference());
                            } catch (Exception e) {
                                log.error("Failed to record maintenance notification for booking {} (schedule {}): {}",
                                        booking.getBookingId(), scheduleId, e.getMessage());
                            }
                        }
                    }
                });
            }
            log.info("User {} (admin={}) deactivated schedule {} in MAINTENANCE mode ({} confirmed bookings impacted)",
                    authenticatedUserId, isAdmin, scheduleId, confirmedBookings.size());
            return scheduleMapper.toResponse(saved);
        }

        // Mode: CANCEL_ALL_SHOWS
        ShowService ss = showService();
        if (ss != null) {
            ss.cancelScheduledShowsForScheduleInTx(scheduleId, trimmedReason);
        }
        if (schedule.getScheduleStatus() != ScheduleStatus.INACTIVE) {
            schedule.setScheduleStatus(ScheduleStatus.INACTIVE);
            schedule = scheduleRepository.save(schedule);
        }
        log.info("User {} (admin={}) deactivated schedule {} in CANCEL_ALL_SHOWS mode",
                authenticatedUserId, isAdmin, scheduleId);
        return scheduleMapper.toResponse(schedule);
    }

    @Override
    @Transactional
    public void deleteSchedule(Long scheduleId, Long authenticatedUserId, boolean isAdmin) {
        Schedule existing = findScheduleById(scheduleId);
        theatreService.lockTheatreForUpdate(existing.getTheatreId());
        Schedule schedule = scheduleRepository.findByIdForUpdate(scheduleId)
                .or(() -> scheduleRepository.findById(scheduleId))
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
        theatreService.getManagementTheatre(schedule.getTheatreId(), authenticatedUserId, isAdmin);

        if (schedule.getScheduleStatus() == ScheduleStatus.EXPIRED) {
            throw new ConflictException("Cannot delete an EXPIRED schedule");
        }
        ShowService ss = showService();
        if (ss != null && ss.existsAnyShowForSchedule(scheduleId)) {
            throw new ScheduleDependencyConflictException("Cannot delete schedule because existing shows reference it");
        }
        try {
            scheduleMovieReleaseRepository.deleteByIdScheduleId(scheduleId);
            scheduleMovieReleaseRepository.flush();
            scheduleRepository.delete(schedule);
            scheduleRepository.flush();
            log.info("Deleted schedule id: {}", scheduleId);
        } catch (DataIntegrityViolationException ex) {
            if (DatabaseConstraintUtils.isConstraintViolation(ex, "fk_shows_schedule", "fk_shows_schedule_movie_release")) {
                throw new ScheduleDependencyConflictException("Cannot delete schedule because existing records reference it", ex);
            }
            throw ex;
        }
    }

    @Override
    @Transactional
    public ScheduleMovieReleaseReference addMovieReleaseToSchedule(
            Long scheduleId, AddMovieReleaseToScheduleRequest request, Long authenticatedUserId, boolean isAdmin) {
        Schedule existing = findScheduleById(scheduleId);
        theatreService.lockTheatreForUpdate(existing.getTheatreId());
        Schedule schedule = scheduleRepository.findByIdForUpdate(scheduleId)
                .or(() -> scheduleRepository.findById(scheduleId))
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
        theatreService.getManagementTheatre(schedule.getTheatreId(), authenticatedUserId, isAdmin);

        if (schedule.getScheduleStatus() == ScheduleStatus.EXPIRED) {
            throw new ConflictException("Cannot add movie release to an EXPIRED schedule");
        }
        if (schedule.getScheduleStatus() != ScheduleStatus.DRAFT && schedule.getScheduleStatus() != ScheduleStatus.ACTIVE) {
            throw new ConflictException("Cannot add movie release to schedule with status: " + schedule.getScheduleStatus());
        }

        MovieService ms = movieService();
        if (ms != null) {
            MovieResponse movie = ms.getMovieById(request.getMovieId());
            if (movie != null && movie.getMovieStatus() != null && movie.getMovieStatus() != MovieStatus.ACTIVE) {
                throw new ConflictException("Cannot add inactive movie " + request.getMovieId() + " to schedule");
            }
        }
        MovieReleaseResponse release = movieReleaseService.getMovieRelease(
                request.getMovieId(), request.getMovieReleaseId(), true);
        if (release != null && release.getReleaseStatus() != null && release.getReleaseStatus() != MovieReleaseStatus.ACTIVE) {
            throw new ConflictException("Cannot add inactive movie release ("
                    + request.getMovieId() + ", " + request.getMovieReleaseId() + ") to schedule");
        }

        if (scheduleMovieReleaseRepository.existsByIdScheduleIdAndIdMovieIdAndIdMovieReleaseId(
                scheduleId, request.getMovieId(), request.getMovieReleaseId())) {
            throw new DuplicateScheduleMovieReleaseException(scheduleId, request.getMovieId(), request.getMovieReleaseId());
        }

        ScheduleMovieReleaseId id = new ScheduleMovieReleaseId(scheduleId, request.getMovieId(), request.getMovieReleaseId());
        ScheduleMovieRelease association = ScheduleMovieRelease.builder()
                .id(id)
                .schedule(schedule)
                .build();

        ScheduleMovieRelease saved = scheduleMovieReleaseRepository.save(association);
        log.info("Added movie release (movieId={}, releaseId={}) to schedule {}",
                request.getMovieId(), request.getMovieReleaseId(), scheduleId);
        return new ScheduleMovieReleaseReference(saved.getId().getMovieId(), saved.getId().getMovieReleaseId());
    }

    @Override
    @Transactional(readOnly = true)
    public List<ScheduleMovieReleaseReference> getVisibleMovieReleasesForSchedule(Long scheduleId) {
        findScheduleForCallerVisibility(scheduleId);
        List<ScheduleMovieRelease> associations = scheduleMovieReleaseRepository.findByIdScheduleId(scheduleId);
        return scheduleMapper.toReferenceList(associations);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ScheduleMovieReleaseReference> getMovieReleasesForSchedule(Long scheduleId) {
        findScheduleById(scheduleId);
        List<ScheduleMovieRelease> associations = scheduleMovieReleaseRepository.findByIdScheduleId(scheduleId);
        return scheduleMapper.toReferenceList(associations);
    }

    @Override
    @Transactional
    public void removeMovieReleaseFromSchedule(
            Long scheduleId, Long movieId, Long movieReleaseId, Long authenticatedUserId, boolean isAdmin) {
        Schedule existing = findScheduleById(scheduleId);
        theatreService.lockTheatreForUpdate(existing.getTheatreId());
        Schedule schedule = scheduleRepository.findByIdForUpdate(scheduleId)
                .or(() -> scheduleRepository.findById(scheduleId))
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
        theatreService.getManagementTheatre(schedule.getTheatreId(), authenticatedUserId, isAdmin);

        if (schedule.getScheduleStatus() == ScheduleStatus.EXPIRED) {
            throw new ConflictException("Cannot remove movie release from an EXPIRED schedule");
        }

        ShowService ss = showService();
        if (ss != null && ss.existsShowForScheduleAndMovieRelease(scheduleId, movieId, movieReleaseId)) {
            throw new ScheduleDependencyConflictException(
                    "Cannot remove movie release from schedule because existing shows reference it");
        }

        ScheduleMovieRelease association = scheduleMovieReleaseRepository
                .findByIdScheduleIdAndIdMovieIdAndIdMovieReleaseId(scheduleId, movieId, movieReleaseId)
                .orElseThrow(() -> new ScheduleMovieReleaseNotFoundException(scheduleId, movieId, movieReleaseId));
        try {
            scheduleMovieReleaseRepository.delete(association);
            scheduleMovieReleaseRepository.flush();
            log.info("Removed movie release (movieId={}, releaseId={}) from schedule {}", movieId, movieReleaseId, scheduleId);
        } catch (DataIntegrityViolationException ex) {
            if (DatabaseConstraintUtils.isConstraintViolation(ex, "fk_shows_schedule_movie_release")) {
                throw new ScheduleDependencyConflictException("Cannot remove movie release from schedule because existing shows reference it", ex);
            }
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isMovieReleaseScheduled(Long scheduleId, Long movieId, Long movieReleaseId) {
        if (scheduleId == null || movieId == null || movieReleaseId == null) {
            return false;
        }
        return scheduleMovieReleaseRepository.existsByIdScheduleIdAndIdMovieIdAndIdMovieReleaseId(
                scheduleId, movieId, movieReleaseId);
    }

    @Override
    @Transactional
    public ScheduleResponse lockScheduleForShare(Long scheduleId) {
        Schedule schedule = scheduleRepository.findByIdForShare(scheduleId)
                .or(() -> scheduleRepository.findById(scheduleId))
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
        refreshIfPresent(schedule);
        return scheduleMapper.toResponse(schedule);
    }

    @Override
    @Transactional
    public ScheduleResponse lockScheduleForUpdate(Long scheduleId) {
        Schedule schedule = scheduleRepository.findByIdForUpdate(scheduleId)
                .or(() -> scheduleRepository.findById(scheduleId))
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
        refreshIfPresent(schedule);
        return scheduleMapper.toResponse(schedule);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void deactivateAllSchedulesForTheatres(List<Long> theatreIds) {
        if (theatreIds == null || theatreIds.isEmpty()) {
            return;
        }

        List<Schedule> schedules = scheduleRepository.findByTheatreIdInOrderByScheduleIdAscForUpdate(theatreIds);
        if (schedules.isEmpty()) {
            log.info("No schedules found for theatres {}", theatreIds);
            return;
        }

        int deactivatedCount = 0;
        for (Schedule schedule : schedules) {
            if (schedule.getScheduleStatus() == ScheduleStatus.DRAFT ||
                schedule.getScheduleStatus() == ScheduleStatus.ACTIVE) {
                schedule.setScheduleStatus(ScheduleStatus.INACTIVE);
                deactivatedCount++;
            }
            // Genuinely EXPIRED schedules remain EXPIRED
        }

        scheduleRepository.saveAll(schedules);
        log.info("Deactivated {} schedules (to INACTIVE) across theatres {}", deactivatedCount, theatreIds);
    }

    @Override
    @Transactional
    public ScheduleResponse reactivateSchedule(Long scheduleId, Long authenticatedUserId, boolean isAdmin) {
        // Step 1 — Initial schedule lookup without acquiring an exclusive schedule lock
        Schedule existing = findScheduleById(scheduleId);
        Long theatreId = existing.getTheatreId();

        // Step 2 — Lock parent theatre using existing theatre-service locking mechanism (Theatre -> Schedule)
        TheatreManagementResponse lockedTheatre = theatreService.lockTheatreForShare(theatreId);

        // Step 3 — Revalidate theatre ownership using latest locked state
        Long currentOwnerId = lockedTheatre.getOwnerUserId();
        if (!isAdmin && !currentOwnerId.equals(authenticatedUserId)) {
            throw new TheatreAccessDeniedException(String.format(
                    "User %d does not have ownership permission for theatre %d",
                    authenticatedUserId, theatreId));
        }

        // Step 4 — Validate parent theatre status
        if (lockedTheatre.getTheatreStatus() != TheatreStatus.ACTIVE) {
            throw new ConflictException("Cannot reactivate schedule: parent theatre " + theatreId + " is " + lockedTheatre.getTheatreStatus());
        }

        // Step 5 — Validate current owner account
        UserResponse owner = userService.lockUserForShare(currentOwnerId);
        if (owner.getRole() != UserRole.HOST || owner.getAccountStatus() != UserAccountStatus.ACTIVE) {
            throw new ConflictException("Cannot reactivate schedule: owner " + currentOwnerId + " is not an active host");
        }

        // Step 6 — Lock schedule exclusively after parent theatre lock
        Schedule schedule = scheduleRepository.findByIdForUpdate(scheduleId)
                .or(() -> scheduleRepository.findById(scheduleId))
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));

        if (!schedule.getTheatreId().equals(theatreId)) {
            throw new ConflictException("Schedule theatre association was modified concurrently; please retry");
        }

        // Step 7 — Apply schedule lifecycle rules
        if (schedule.getScheduleStatus() == ScheduleStatus.ACTIVE) {
            return scheduleMapper.toResponse(schedule); // Idempotent return
        }
        if (schedule.getScheduleStatus() == ScheduleStatus.EXPIRED) {
            throw new ConflictException("Cannot reactivate an EXPIRED schedule");
        }
        if (schedule.getScheduleStatus() == ScheduleStatus.DRAFT) {
            throw new ConflictException("Cannot reactivate a DRAFT schedule; publish the schedule instead");
        }
        if (schedule.getScheduleStatus() != ScheduleStatus.INACTIVE) {
            throw new ConflictException("Cannot reactivate schedule with status: " + schedule.getScheduleStatus());
        }
        LocalDate today = currentDate();
        if (schedule.getToDate() != null && schedule.getToDate().isBefore(today)) {
            throw new ConflictException(String.format(
                    "Cannot reactivate schedule %d because its window has already ended (toDate: %s, currentDate: %s)",
                    scheduleId, schedule.getToDate(), today));
        }

        schedule.setScheduleStatus(ScheduleStatus.ACTIVE);
        Schedule saved = scheduleRepository.save(schedule);
        log.info("User {} (admin={}) reactivated schedule id: {} for theatre id: {}",
                authenticatedUserId, isAdmin, scheduleId, theatreId);
        return scheduleMapper.toResponse(saved);
    }

    private Schedule findScheduleById(Long scheduleId) {
        return scheduleRepository.findById(scheduleId)
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
    }

    private void validateScheduleDates(LocalDate fromDate, LocalDate toDate, LocalDate bookingStartDate) {
        if (fromDate == null) {
            throw new IllegalArgumentException("fromDate is required");
        }
        if (fromDate.getDayOfWeek() != DayOfWeek.FRIDAY) {
            throw new IllegalArgumentException("Schedule fromDate must be a Friday");
        }
        if (toDate == null) {
            throw new IllegalArgumentException("toDate is required");
        }
        if (!toDate.equals(fromDate.plusDays(6))) {
            throw new IllegalArgumentException("Schedule toDate must be exactly 6 days after fromDate (Thursday)");
        }
        if (bookingStartDate == null) {
            throw new IllegalArgumentException("bookingStartDate is required");
        }
        if (bookingStartDate.isAfter(fromDate)) {
            throw new IllegalArgumentException("bookingStartDate cannot be after fromDate");
        }
        if (bookingStartDate.isBefore(fromDate.minusDays(7))) {
            throw new IllegalArgumentException("bookingStartDate cannot be earlier than 7 days before fromDate");
        }
    }

    private void validateActiveTheatreAndHost(TheatreManagementResponse theatre, Long theatreId) {
        if (theatre == null) {
            return;
        }
        if (theatre.getTheatreStatus() != null && theatre.getTheatreStatus() != TheatreStatus.ACTIVE) {
            throw new ConflictException("Cannot proceed: theatre " + theatreId + " is " + theatre.getTheatreStatus());
        }
        Long ownerId = theatre.getOwnerUserId();
        if (ownerId != null) {
            UserResponse owner = userService.lockUserForShare(ownerId);
            if (owner != null && (owner.getRole() != UserRole.HOST || owner.getAccountStatus() != UserAccountStatus.ACTIVE)) {
                throw new ConflictException("Cannot proceed: owner " + ownerId + " is not an active host");
            }
        }
    }

    private LocalDate currentDate() {
        Clock effective = clock != null ? clock : Clock.system(ZoneId.of("Asia/Kolkata"));
        return LocalDate.now(effective);
    }

    private ShowService showService() {
        return resolveProvider(showServiceProvider, ShowService.class);
    }

    private BookingService bookingService() {
        return resolveProvider(bookingServiceProvider, BookingService.class);
    }

    private NotificationService notificationService() {
        return resolveProvider(notificationServiceProvider, NotificationService.class);
    }

    private MovieService movieService() {
        return resolveProvider(movieServiceProvider, MovieService.class);
    }

    private <T> T resolveProvider(ObjectProvider<T> provider, Class<T> type) {
        if (provider == null) {
            return null;
        }
        ObjectProvider<?> raw = provider;
        Object bean = raw.getIfAvailable();
        return type.isInstance(bean) ? type.cast(bean) : null;
    }
}
