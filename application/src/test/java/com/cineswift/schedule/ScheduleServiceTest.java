package com.cineswift.schedule;

import com.cineswift.booking.api.service.BookingService;
import com.cineswift.common.exception.ConflictException;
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
import com.cineswift.schedule.internal.mapper.ScheduleMapper;
import com.cineswift.schedule.internal.model.Schedule;
import com.cineswift.schedule.internal.model.ScheduleMovieRelease;
import com.cineswift.schedule.internal.model.ScheduleMovieReleaseId;
import com.cineswift.schedule.internal.repository.ScheduleMovieReleaseRepository;
import com.cineswift.schedule.internal.repository.ScheduleRepository;
import com.cineswift.schedule.internal.service.ScheduleServiceImpl;
import com.cineswift.show.api.dto.ShowResponse;
import com.cineswift.show.api.service.ShowService;
import com.cineswift.theatre.api.dto.TheatreManagementResponse;
import com.cineswift.theatre.api.exception.TheatreAccessDeniedException;
import com.cineswift.theatre.api.model.TheatreStatus;
import com.cineswift.theatre.api.service.TheatreService;
import com.cineswift.user.api.dto.UserResponse;
import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ScheduleServiceTest {

    @Mock
    private ScheduleRepository scheduleRepository;

    @Mock
    private ScheduleMovieReleaseRepository scheduleMovieReleaseRepository;

    @Mock
    private TheatreService theatreService;

    @Mock
    private MovieReleaseService movieReleaseService;

    @Mock
    private ScheduleMapper scheduleMapper;

    @Mock
    private ObjectProvider<ShowService> showServiceProvider;

    @Mock
    private ShowService showService;

    @Mock
    private com.cineswift.user.api.service.UserService userService;

    @Mock
    private Clock clock;

    @Mock
    private ObjectProvider<BookingService> bookingServiceProvider;

    @Mock
    private ObjectProvider<NotificationService> notificationServiceProvider;

    @Mock
    private ObjectProvider<MovieService> movieServiceProvider;

    private ScheduleServiceImpl scheduleService;

    @org.junit.jupiter.api.BeforeEach
    void setupFixedClock() {
        Clock fixed = Clock.fixed(Instant.parse("2026-10-10T04:30:00Z"), ZoneId.of("Asia/Kolkata"));
        lenient().when(clock.instant()).thenReturn(fixed.instant());
        lenient().when(clock.getZone()).thenReturn(fixed.getZone());
        scheduleService = new ScheduleServiceImpl(
                scheduleRepository,
                scheduleMovieReleaseRepository,
                theatreService,
                movieReleaseService,
                scheduleMapper,
                showServiceProvider,
                userService,
                clock,
                bookingServiceProvider,
                notificationServiceProvider,
                movieServiceProvider);
    }

    // Helper: Friday Oct 9 2026 to Thursday Oct 15 2026
    private final LocalDate friday = LocalDate.of(2026, 10, 9);
    private final LocalDate thursday = LocalDate.of(2026, 10, 15);
    private final LocalDate bookingStart = LocalDate.of(2026, 10, 5);

    @Test
    @DisplayName("createSchedule validates Friday start date requirement")
    void createScheduleRequiresFriday() {
        LocalDate saturday = LocalDate.of(2026, 10, 10);
        CreateScheduleRequest req = CreateScheduleRequest.builder()
                .theatreId(10L)
                .fromDate(saturday)
                .toDate(saturday.plusDays(6))
                .bookingStartDate(saturday.minusDays(2))
                .build();

        assertThatThrownBy(() -> scheduleService.createSchedule(req, 1L, false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("must be a Friday");
    }

    @Test
    @DisplayName("createSchedule validates toDate is exactly 6 days after fromDate (Thursday)")
    void createScheduleRequiresThursday() {
        CreateScheduleRequest req = CreateScheduleRequest.builder()
                .theatreId(10L)
                .fromDate(friday)
                .toDate(friday.plusDays(5)) // Not 6 days
                .bookingStartDate(bookingStart)
                .build();

        assertThatThrownBy(() -> scheduleService.createSchedule(req, 1L, false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("must be exactly 6 days after fromDate");
    }

    @Test
    @DisplayName("createSchedule validates bookingStartDate cannot be after fromDate")
    void createScheduleBookingStartAfterFromDateThrows() {
        CreateScheduleRequest req = CreateScheduleRequest.builder()
                .theatreId(10L)
                .fromDate(friday)
                .toDate(thursday)
                .bookingStartDate(friday.plusDays(1))
                .build();

        assertThatThrownBy(() -> scheduleService.createSchedule(req, 1L, false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("bookingStartDate cannot be after fromDate");
    }

    @Test
    @DisplayName("createSchedule succeeds with valid Friday-Thursday window and DRAFT status")
    void createScheduleSuccess() {
        CreateScheduleRequest req = CreateScheduleRequest.builder()
                .theatreId(10L)
                .fromDate(friday)
                .toDate(thursday)
                .bookingStartDate(bookingStart)
                .build();

        Schedule saved = Schedule.builder().scheduleId(100L).theatreId(10L).scheduleStatus(ScheduleStatus.DRAFT).build();
        ScheduleResponse res = ScheduleResponse.builder().scheduleId(100L).theatreId(10L).scheduleStatus(ScheduleStatus.DRAFT).build();

        when(scheduleRepository.existsByTheatreIdAndFromDateAndToDate(10L, friday, thursday)).thenReturn(false);
        when(scheduleRepository.save(any(Schedule.class))).thenReturn(saved);
        when(scheduleMapper.toResponse(saved)).thenReturn(res);

        ScheduleResponse actual = scheduleService.createSchedule(req, 1L, false);

        assertThat(actual.getScheduleId()).isEqualTo(100L);
        assertThat(actual.getScheduleStatus()).isEqualTo(ScheduleStatus.DRAFT);
    }

    @Test
    @DisplayName("updateSchedule throws ScheduleDependencyConflictException when existing shows fall outside new window")
    void updateScheduleShowsOutsideWindowThrows() {
        Schedule schedule = Schedule.builder()
                .scheduleId(100L)
                .theatreId(10L)
                .fromDate(friday)
                .toDate(thursday)
                .bookingStartDate(bookingStart)
                .build();

        // Shifting window forward to next Friday
        LocalDate nextFriday = friday.plusWeeks(1);
        LocalDate nextThursday = thursday.plusWeeks(1);

        UpdateScheduleRequest req = UpdateScheduleRequest.builder()
                .fromDate(nextFriday)
                .toDate(nextThursday)
                .bookingStartDate(friday)
                .build();

        ShowResponse showOnOldFriday = ShowResponse.builder().showDate(friday).build();

        when(scheduleRepository.findById(100L)).thenReturn(Optional.of(schedule));
        when(scheduleRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(schedule));
        when(scheduleRepository.findByTheatreIdAndFromDateAndToDate(10L, nextFriday, nextThursday)).thenReturn(Optional.empty());
        when(showServiceProvider.getIfAvailable()).thenReturn(showService);
        when(showService.getShowsByScheduleForManagement(100L)).thenReturn(List.of(showOnOldFriday));

        assertThatThrownBy(() -> scheduleService.updateSchedule(100L, req, 1L, false))
                .isInstanceOf(ScheduleDependencyConflictException.class)
                .hasMessageContaining("existing shows fall outside the new window");
    }

    @Test
    @DisplayName("deleteSchedule translates fk_shows_schedule to ScheduleDependencyConflictException")
    void deleteScheduleTranslatesFkShows() {
        Schedule schedule = Schedule.builder().scheduleId(100L).theatreId(10L).build();
        when(scheduleRepository.findById(100L)).thenReturn(Optional.of(schedule));

        SQLException sqlEx = new SQLException("fk_shows_schedule", "23503");
        ConstraintViolationException cve = new ConstraintViolationException("FK error", sqlEx, "fk_shows_schedule");
        DataIntegrityViolationException dive = new DataIntegrityViolationException("Constraint violation", cve);

        doThrow(dive).when(scheduleRepository).flush();

        assertThatThrownBy(() -> scheduleService.deleteSchedule(100L, 1L, false))
                .isInstanceOf(ScheduleDependencyConflictException.class);
    }

    @Test
    @DisplayName("addMovieReleaseToSchedule throws DuplicateScheduleMovieReleaseException on duplicate")
    void addMovieReleaseDuplicateThrows() {
        Schedule schedule = Schedule.builder().scheduleId(100L).theatreId(10L).scheduleStatus(ScheduleStatus.DRAFT).build();
        AddMovieReleaseToScheduleRequest req = AddMovieReleaseToScheduleRequest.builder().movieId(5L).movieReleaseId(1L).build();

        when(scheduleRepository.findById(100L)).thenReturn(Optional.of(schedule));
        when(scheduleMovieReleaseRepository.existsByIdScheduleIdAndIdMovieIdAndIdMovieReleaseId(100L, 5L, 1L)).thenReturn(true);

        assertThatThrownBy(() -> scheduleService.addMovieReleaseToSchedule(100L, req, 1L, false))
                .isInstanceOf(DuplicateScheduleMovieReleaseException.class);
    }

    @Test
    @DisplayName("removeMovieReleaseFromSchedule translates fk_shows_schedule_movie_release to ScheduleDependencyConflictException")
    void removeMovieReleaseTranslatesFkShows() {
        Schedule schedule = Schedule.builder().scheduleId(100L).theatreId(10L).build();
        ScheduleMovieRelease association = ScheduleMovieRelease.builder()
                .id(new ScheduleMovieReleaseId(100L, 5L, 1L))
                .schedule(schedule)
                .build();

        when(scheduleRepository.findById(100L)).thenReturn(Optional.of(schedule));
        when(scheduleMovieReleaseRepository.findByIdScheduleIdAndIdMovieIdAndIdMovieReleaseId(100L, 5L, 1L))
                .thenReturn(Optional.of(association));

        SQLException sqlEx = new SQLException("fk_shows_schedule_movie_release", "23503");
        ConstraintViolationException cve = new ConstraintViolationException("FK error", sqlEx, "fk_shows_schedule_movie_release");
        DataIntegrityViolationException dive = new DataIntegrityViolationException("Constraint violation", cve);

        doThrow(dive).when(scheduleMovieReleaseRepository).flush();

        assertThatThrownBy(() -> scheduleService.removeMovieReleaseFromSchedule(100L, 5L, 1L, 1L, false))
                .isInstanceOf(ScheduleDependencyConflictException.class)
                .hasMessageContaining("existing shows reference it");
    }

    @Test
    @DisplayName("updateSchedule rejects INACTIVE to ACTIVE transition to prevent bypass")
    void updateScheduleRejectsInactiveToActiveBypass() {
        Schedule schedule = Schedule.builder()
                .scheduleId(100L)
                .theatreId(10L)
                .fromDate(friday)
                .toDate(thursday)
                .bookingStartDate(bookingStart)
                .scheduleStatus(ScheduleStatus.INACTIVE)
                .build();

        when(scheduleRepository.findById(100L)).thenReturn(Optional.of(schedule));
        when(scheduleRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(schedule));

        UpdateScheduleRequest req = UpdateScheduleRequest.builder()
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build();

        assertThatThrownBy(() -> scheduleService.updateSchedule(100L, req, 1L, false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Schedule status cannot be changed via update; use the lifecycle endpoints instead");
    }

    @Test
    @DisplayName("updateSchedule rejects status changes on EXPIRED schedule")
    void updateScheduleRejectsExpiredScheduleStatusModification() {
        Schedule schedule = Schedule.builder()
                .scheduleId(100L)
                .theatreId(10L)
                .fromDate(friday)
                .toDate(thursday)
                .bookingStartDate(bookingStart)
                .scheduleStatus(ScheduleStatus.EXPIRED)
                .build();

        when(scheduleRepository.findById(100L)).thenReturn(Optional.of(schedule));
        when(scheduleRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(schedule));

        UpdateScheduleRequest req = UpdateScheduleRequest.builder()
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build();

        assertThatThrownBy(() -> scheduleService.updateSchedule(100L, req, 1L, false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Cannot modify an EXPIRED schedule");
    }

    @Test
    @DisplayName("updateSchedule rejects modification on EXPIRED schedule for ADMIN")
    void updateScheduleRejectsExpiredScheduleModification_forAdmin() {
        Schedule schedule = Schedule.builder()
                .scheduleId(100L)
                .theatreId(10L)
                .fromDate(friday)
                .toDate(thursday)
                .bookingStartDate(bookingStart)
                .scheduleStatus(ScheduleStatus.EXPIRED)
                .build();

        when(scheduleRepository.findById(100L)).thenReturn(Optional.of(schedule));
        when(scheduleRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(schedule));

        UpdateScheduleRequest req = UpdateScheduleRequest.builder()
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build();

        assertThatThrownBy(() -> scheduleService.updateSchedule(100L, req, 999L, true))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Cannot modify an EXPIRED schedule");
    }

    @Test
    @DisplayName("updateSchedule rejects date changes on EXPIRED schedule")
    void updateScheduleRejectsExpiredScheduleDateModification() {
        Schedule schedule = Schedule.builder()
                .scheduleId(100L)
                .theatreId(10L)
                .fromDate(friday)
                .toDate(thursday)
                .bookingStartDate(bookingStart)
                .scheduleStatus(ScheduleStatus.EXPIRED)
                .build();

        when(scheduleRepository.findById(100L)).thenReturn(Optional.of(schedule));
        when(scheduleRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(schedule));

        UpdateScheduleRequest req = UpdateScheduleRequest.builder()
                .fromDate(friday.plusWeeks(1))
                .toDate(thursday.plusWeeks(1))
                .build();

        assertThatThrownBy(() -> scheduleService.updateSchedule(100L, req, 1L, false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Cannot modify an EXPIRED schedule");
    }

    @Test
    @DisplayName("deleteSchedule rejects deletion of EXPIRED schedule with ConflictException")
    void deleteScheduleRejectsExpiredSchedule() {
        Schedule schedule = Schedule.builder()
                .scheduleId(100L)
                .theatreId(10L)
                .scheduleStatus(ScheduleStatus.EXPIRED)
                .build();

        when(scheduleRepository.findById(100L)).thenReturn(Optional.of(schedule));
        when(scheduleRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(schedule));

        assertThatThrownBy(() -> scheduleService.deleteSchedule(100L, 1L, false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Cannot delete an EXPIRED schedule");
    }

    @Test
    @DisplayName("addMovieReleaseToSchedule rejects adding release to EXPIRED schedule")
    void addMovieReleaseToScheduleRejectsExpiredSchedule() {
        Schedule schedule = Schedule.builder()
                .scheduleId(100L)
                .theatreId(10L)
                .scheduleStatus(ScheduleStatus.EXPIRED)
                .build();

        when(scheduleRepository.findById(100L)).thenReturn(Optional.of(schedule));

        AddMovieReleaseToScheduleRequest req = AddMovieReleaseToScheduleRequest.builder()
                .movieId(5L)
                .movieReleaseId(1L)
                .build();

        assertThatThrownBy(() -> scheduleService.addMovieReleaseToSchedule(100L, req, 1L, false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Cannot add movie release to an EXPIRED schedule");
    }

    @Test
    @DisplayName("removeMovieReleaseFromSchedule rejects removing release from EXPIRED schedule")
    void removeMovieReleaseFromScheduleRejectsExpiredSchedule() {
        Schedule schedule = Schedule.builder()
                .scheduleId(100L)
                .theatreId(10L)
                .scheduleStatus(ScheduleStatus.EXPIRED)
                .build();

        when(scheduleRepository.findById(100L)).thenReturn(Optional.of(schedule));

        assertThatThrownBy(() -> scheduleService.removeMovieReleaseFromSchedule(100L, 5L, 1L, 1L, false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Cannot remove movie release from an EXPIRED schedule");
    }

    @Test
    @DisplayName("reactivateSchedule revalidates ownership under locked theatre and rejects previous owner")
    void reactivateScheduleRevalidatesOwnershipRejectsPreviousOwner() {
        Long scheduleId = 100L;
        Long theatreId = 10L;
        Long previousOwnerId = 1L;
        Long newOwnerId = 2L;

        Schedule schedule = Schedule.builder()
                .scheduleId(scheduleId)
                .theatreId(theatreId)
                .scheduleStatus(ScheduleStatus.INACTIVE)
                .build();

        TheatreManagementResponse lockedTheatre = TheatreManagementResponse.builder()
                .theatreId(theatreId)
                .ownerUserId(newOwnerId)
                .theatreStatus(TheatreStatus.ACTIVE)
                .build();

        when(scheduleRepository.findById(scheduleId)).thenReturn(Optional.of(schedule));
        when(theatreService.lockTheatreForShare(theatreId)).thenReturn(lockedTheatre);

        assertThatThrownBy(() -> scheduleService.reactivateSchedule(scheduleId, previousOwnerId, false))
                .isInstanceOf(TheatreAccessDeniedException.class)
                .hasMessageContaining("User " + previousOwnerId + " does not have ownership permission for theatre " + theatreId);
    }

    @Test
    @DisplayName("reactivateSchedule succeeds for new owner after theatre ownership transfer")
    void reactivateScheduleSucceedsForNewOwnerAfterTransfer() {
        Long scheduleId = 100L;
        Long theatreId = 10L;
        Long newOwnerId = 2L;

        Schedule schedule = Schedule.builder()
                .scheduleId(scheduleId)
                .theatreId(theatreId)
                .scheduleStatus(ScheduleStatus.INACTIVE)
                .build();

        TheatreManagementResponse lockedTheatre = TheatreManagementResponse.builder()
                .theatreId(theatreId)
                .ownerUserId(newOwnerId)
                .theatreStatus(TheatreStatus.ACTIVE)
                .build();

        UserResponse hostUser = UserResponse.builder()
                .userId(newOwnerId)
                .role(UserRole.HOST)
                .accountStatus(UserAccountStatus.ACTIVE)
                .build();

        ScheduleResponse expectedResponse = ScheduleResponse.builder()
                .scheduleId(scheduleId)
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build();

        when(scheduleRepository.findById(scheduleId)).thenReturn(Optional.of(schedule));
        when(theatreService.lockTheatreForShare(theatreId)).thenReturn(lockedTheatre);
        when(userService.lockUserForShare(newOwnerId)).thenReturn(hostUser);
        when(scheduleRepository.findByIdForUpdate(scheduleId)).thenReturn(Optional.of(schedule));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));
        when(scheduleMapper.toResponse(any(Schedule.class))).thenReturn(expectedResponse);

        ScheduleResponse result = scheduleService.reactivateSchedule(scheduleId, newOwnerId, false);
        assertThat(result.getScheduleStatus()).isEqualTo(ScheduleStatus.ACTIVE);
        assertThat(schedule.getScheduleStatus()).isEqualTo(ScheduleStatus.ACTIVE);
    }

    @Test
    @DisplayName("reactivateSchedule succeeds for ADMIN even when ownership differs")
    void reactivateScheduleSucceedsForAdmin() {
        Long scheduleId = 100L;
        Long theatreId = 10L;
        Long ownerId = 2L;
        Long adminId = 999L;

        Schedule schedule = Schedule.builder()
                .scheduleId(scheduleId)
                .theatreId(theatreId)
                .scheduleStatus(ScheduleStatus.INACTIVE)
                .build();

        TheatreManagementResponse lockedTheatre = TheatreManagementResponse.builder()
                .theatreId(theatreId)
                .ownerUserId(ownerId)
                .theatreStatus(TheatreStatus.ACTIVE)
                .build();

        UserResponse hostUser = UserResponse.builder()
                .userId(ownerId)
                .role(UserRole.HOST)
                .accountStatus(UserAccountStatus.ACTIVE)
                .build();

        ScheduleResponse expectedResponse = ScheduleResponse.builder()
                .scheduleId(scheduleId)
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build();

        when(scheduleRepository.findById(scheduleId)).thenReturn(Optional.of(schedule));
        when(theatreService.lockTheatreForShare(theatreId)).thenReturn(lockedTheatre);
        when(userService.lockUserForShare(ownerId)).thenReturn(hostUser);
        when(scheduleRepository.findByIdForUpdate(scheduleId)).thenReturn(Optional.of(schedule));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));
        when(scheduleMapper.toResponse(any(Schedule.class))).thenReturn(expectedResponse);

        ScheduleResponse result = scheduleService.reactivateSchedule(scheduleId, adminId, true);
        assertThat(result.getScheduleStatus()).isEqualTo(ScheduleStatus.ACTIVE);
        assertThat(schedule.getScheduleStatus()).isEqualTo(ScheduleStatus.ACTIVE);
    }

    @Test
    @DisplayName("reactivateSchedule verifies canonical lock order: Theatre lock before Schedule lock")
    void reactivateScheduleVerifiesLockOrdering() {
        Long scheduleId = 100L;
        Long theatreId = 10L;
        Long ownerId = 1L;

        Schedule schedule = Schedule.builder()
                .scheduleId(scheduleId)
                .theatreId(theatreId)
                .scheduleStatus(ScheduleStatus.INACTIVE)
                .build();

        TheatreManagementResponse lockedTheatre = TheatreManagementResponse.builder()
                .theatreId(theatreId)
                .ownerUserId(ownerId)
                .theatreStatus(TheatreStatus.ACTIVE)
                .build();

        UserResponse hostUser = UserResponse.builder()
                .userId(ownerId)
                .role(UserRole.HOST)
                .accountStatus(UserAccountStatus.ACTIVE)
                .build();

        when(scheduleRepository.findById(scheduleId)).thenReturn(Optional.of(schedule));
        when(theatreService.lockTheatreForShare(theatreId)).thenReturn(lockedTheatre);
        when(userService.lockUserForShare(ownerId)).thenReturn(hostUser);
        when(scheduleRepository.findByIdForUpdate(scheduleId)).thenReturn(Optional.of(schedule));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));
        when(scheduleMapper.toResponse(any(Schedule.class))).thenReturn(ScheduleResponse.builder().build());

        scheduleService.reactivateSchedule(scheduleId, ownerId, false);

        InOrder inOrder = inOrder(theatreService, scheduleRepository);
        inOrder.verify(theatreService).lockTheatreForShare(theatreId);
        inOrder.verify(scheduleRepository).findByIdForUpdate(scheduleId);
    }

    @Test
    @DisplayName("updateSchedule rejects DRAFT to ACTIVE bypass; publishSchedule publishes DRAFT with active movie release")
    void updateScheduleRejectsStatusChangeAndPublishSchedulePublishesDraft() {
        Schedule schedule = Schedule.builder()
                .scheduleId(100L)
                .theatreId(10L)
                .fromDate(friday)
                .toDate(thursday)
                .bookingStartDate(bookingStart)
                .scheduleStatus(ScheduleStatus.DRAFT)
                .build();

        when(scheduleRepository.findById(100L)).thenReturn(Optional.of(schedule));
        when(scheduleRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(schedule));

        UpdateScheduleRequest req = UpdateScheduleRequest.builder()
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build();

        assertThatThrownBy(() -> scheduleService.updateSchedule(100L, req, 1L, false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("lifecycle endpoints");

        TheatreManagementResponse activeTheatre = TheatreManagementResponse.builder()
                .theatreId(10L)
                .ownerUserId(1L)
                .theatreStatus(TheatreStatus.ACTIVE)
                .build();
        UserResponse activeHost = UserResponse.builder()
                .userId(1L)
                .role(UserRole.HOST)
                .accountStatus(UserAccountStatus.ACTIVE)
                .build();
        ScheduleMovieRelease link = ScheduleMovieRelease.builder()
                .id(new ScheduleMovieReleaseId(100L, 5L, 1L))
                .schedule(schedule)
                .build();

        when(theatreService.lockTheatreForShare(10L)).thenReturn(activeTheatre);
        when(userService.lockUserForShare(1L)).thenReturn(activeHost);
        when(scheduleMovieReleaseRepository.findByIdScheduleId(100L)).thenReturn(List.of(link));
        when(movieReleaseService.getMovieRelease(5L, 1L, true))
                .thenReturn(MovieReleaseResponse.builder().movieReleaseId(1L).releaseStatus(MovieReleaseStatus.ACTIVE).build());
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));
        when(scheduleMapper.toResponse(any(Schedule.class)))
                .thenReturn(ScheduleResponse.builder().scheduleId(100L).scheduleStatus(ScheduleStatus.ACTIVE).build());

        ScheduleResponse published = scheduleService.publishSchedule(100L, 1L, false);
        assertThat(published.getScheduleStatus()).isEqualTo(ScheduleStatus.ACTIVE);
        assertThat(schedule.getScheduleStatus()).isEqualTo(ScheduleStatus.ACTIVE);
    }

    @Test
    @DisplayName("deactivateSchedule rejects DRAFT with ConflictException and delegates CANCEL_ALL_SHOWS to ShowService")
    void deactivateScheduleValidatesDraftAndCancelsAllShows() {
        Schedule draftSchedule = Schedule.builder()
                .scheduleId(100L)
                .theatreId(10L)
                .scheduleStatus(ScheduleStatus.DRAFT)
                .build();
        when(scheduleRepository.findById(100L)).thenReturn(Optional.of(draftSchedule));
        when(scheduleRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(draftSchedule));

        assertThatThrownBy(() -> scheduleService.deactivateSchedule(
                100L,
                DeactivateScheduleRequest.builder().mode(ScheduleDeactivationMode.MAINTENANCE).build(),
                1L,
                false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("DRAFT");

        Schedule inactiveSchedule = Schedule.builder()
                .scheduleId(101L)
                .theatreId(10L)
                .scheduleStatus(ScheduleStatus.INACTIVE)
                .build();
        when(scheduleRepository.findById(101L)).thenReturn(Optional.of(inactiveSchedule));
        when(scheduleRepository.findByIdForUpdate(101L)).thenReturn(Optional.of(inactiveSchedule));
        when(showServiceProvider.getIfAvailable()).thenReturn(showService);
        when(scheduleMapper.toResponse(inactiveSchedule))
                .thenReturn(ScheduleResponse.builder().scheduleId(101L).scheduleStatus(ScheduleStatus.INACTIVE).build());

        ScheduleResponse result = scheduleService.deactivateSchedule(
                101L,
                DeactivateScheduleRequest.builder()
                        .mode(ScheduleDeactivationMode.CANCEL_ALL_SHOWS)
                        .cancellationReason("Projector repair")
                        .build(),
                1L,
                false);

        assertThat(result.getScheduleStatus()).isEqualTo(ScheduleStatus.INACTIVE);
        verify(showService).cancelScheduledShowsForScheduleInTx(101L, "Projector repair");
    }

    @Test
    @DisplayName("deactivateAllSchedulesForTheatres cascades DRAFT and ACTIVE to INACTIVE and preserves EXPIRED")
    void deactivateAllSchedulesCascadesCorrectly() {
        Schedule draftSched = Schedule.builder().scheduleId(1L).theatreId(10L).scheduleStatus(ScheduleStatus.DRAFT).build();
        Schedule activeSched = Schedule.builder().scheduleId(2L).theatreId(10L).scheduleStatus(ScheduleStatus.ACTIVE).build();
        Schedule expiredSched = Schedule.builder().scheduleId(3L).theatreId(10L).scheduleStatus(ScheduleStatus.EXPIRED).build();

        when(scheduleRepository.findByTheatreIdInOrderByScheduleIdAscForUpdate(List.of(10L)))
                .thenReturn(List.of(draftSched, activeSched, expiredSched));

        scheduleService.deactivateAllSchedulesForTheatres(List.of(10L));

        assertThat(draftSched.getScheduleStatus()).isEqualTo(ScheduleStatus.INACTIVE);
        assertThat(activeSched.getScheduleStatus()).isEqualTo(ScheduleStatus.INACTIVE);
        assertThat(expiredSched.getScheduleStatus()).isEqualTo(ScheduleStatus.EXPIRED);
        verify(scheduleRepository).saveAll(List.of(draftSched, activeSched, expiredSched));
    }

    @Test
    @DisplayName("getSchedulesByTheatre queries only ACTIVE schedules for customers/non-owning hosts and all schedules for owning hosts/admins")
    void getSchedulesByTheatreFiltersByCallerRole() {
        Schedule activeSched = Schedule.builder().scheduleId(2L).theatreId(10L).scheduleStatus(ScheduleStatus.ACTIVE).build();
        Schedule draftSched = Schedule.builder().scheduleId(1L).theatreId(10L).scheduleStatus(ScheduleStatus.DRAFT).build();
        ScheduleResponse activeResp = ScheduleResponse.builder().scheduleId(2L).scheduleStatus(ScheduleStatus.ACTIVE).build();
        ScheduleResponse draftResp = ScheduleResponse.builder().scheduleId(1L).scheduleStatus(ScheduleStatus.DRAFT).build();

        try {
            // Non-owning HOST falls back to public theatre + ACTIVE schedules only
            Jwt otherHostJwt = Jwt.withTokenValue("tok")
                    .header("alg", "HS256")
                    .subject("99")
                    .claim("role", "HOST")
                    .build();
            SecurityContextHolder.getContext().setAuthentication(
                    new JwtAuthenticationToken(otherHostJwt, List.of(new SimpleGrantedAuthority("ROLE_HOST"))));
            when(theatreService.getManagementTheatre(10L, 99L, false))
                    .thenThrow(new TheatreAccessDeniedException("denied"));
            when(scheduleRepository.findByTheatreIdAndScheduleStatus(10L, ScheduleStatus.ACTIVE))
                    .thenReturn(List.of(activeSched));
            when(scheduleMapper.toResponseList(List.of(activeSched))).thenReturn(List.of(activeResp));

            assertThat(scheduleService.getSchedulesByTheatre(10L)).containsExactly(activeResp);
            verify(theatreService).getPublicTheatre(10L);
            verify(scheduleRepository, never()).findByTheatreId(10L);

            // Owning HOST gets unfiltered management query
            Jwt ownerHostJwt = Jwt.withTokenValue("tok2")
                    .header("alg", "HS256")
                    .subject("1")
                    .claim("role", "HOST")
                    .build();
            SecurityContextHolder.getContext().setAuthentication(
                    new JwtAuthenticationToken(ownerHostJwt, List.of(new SimpleGrantedAuthority("ROLE_HOST"))));
            when(theatreService.getManagementTheatre(10L, 1L, false))
                    .thenReturn(TheatreManagementResponse.builder().theatreId(10L).theatreStatus(TheatreStatus.INACTIVE).build());
            when(scheduleRepository.findByTheatreId(10L)).thenReturn(List.of(draftSched, activeSched));
            when(scheduleMapper.toResponseList(List.of(draftSched, activeSched))).thenReturn(List.of(draftResp, activeResp));

            assertThat(scheduleService.getSchedulesByTheatre(10L)).containsExactly(draftResp, activeResp);
            verify(scheduleRepository).findByTheatreId(10L);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    @DisplayName("getVisibleScheduleById & getVisibleMovieReleasesForSchedule enforce ACTIVE visibility for public callers while preserving internal getScheduleById")
    void getVisibleScheduleAndMovieReleasesCallerVisibilityVsInternal() {
        Schedule draftSched = Schedule.builder().scheduleId(100L).theatreId(10L).scheduleStatus(ScheduleStatus.DRAFT).build();
        ScheduleResponse draftResp = ScheduleResponse.builder().scheduleId(100L).scheduleStatus(ScheduleStatus.DRAFT).build();
        when(scheduleRepository.findById(100L)).thenReturn(Optional.of(draftSched));

        try {
            Jwt customerJwt = Jwt.withTokenValue("tok")
                    .header("alg", "HS256")
                    .subject("50")
                    .claim("role", "CUSTOMER")
                    .build();
            SecurityContextHolder.getContext().setAuthentication(
                    new JwtAuthenticationToken(customerJwt, List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"))));

            assertThatThrownBy(() -> scheduleService.getVisibleScheduleById(100L))
                    .isInstanceOf(ScheduleNotFoundException.class);
            assertThatThrownBy(() -> scheduleService.getVisibleMovieReleasesForSchedule(100L))
                    .isInstanceOf(ScheduleNotFoundException.class);

            when(scheduleMapper.toResponse(draftSched)).thenReturn(draftResp);
            assertThat(scheduleService.getScheduleById(100L)).isEqualTo(draftResp);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}

