package com.cineswift.show;

import com.cineswift.common.exception.ConflictException;
import com.cineswift.movie.api.dto.MovieReleaseResponse;
import com.cineswift.movie.api.dto.MovieResponse;
import com.cineswift.movie.api.exception.ProjectionNotFoundException;
import com.cineswift.movie.api.model.MovieReleaseStatus;
import com.cineswift.movie.api.model.MovieStatus;
import com.cineswift.movie.api.service.MovieProjectionService;
import com.cineswift.movie.api.service.MovieReleaseService;
import com.cineswift.movie.api.service.MovieService;
import com.cineswift.movie.api.service.ProjectionService;
import com.cineswift.schedule.api.dto.ScheduleResponse;
import com.cineswift.schedule.api.model.ScheduleStatus;
import com.cineswift.schedule.api.service.ScheduleService;
import com.cineswift.show.api.dto.CreateShowRequest;
import com.cineswift.show.api.dto.ShowResponse;
import com.cineswift.show.api.dto.UpdateShowRequest;
import com.cineswift.show.api.exception.AuditoriumTheatreMismatchException;
import com.cineswift.show.api.exception.MovieReleaseNotScheduledException;
import com.cineswift.show.api.exception.ShowDateOutOfScheduleWindowException;
import com.cineswift.show.api.exception.ShowTimeConflictException;
import com.cineswift.show.api.exception.UnsupportedProjectionException;
import com.cineswift.show.api.model.ShowStatus;
import com.cineswift.show.internal.mapper.ShowMapper;
import com.cineswift.show.internal.model.Show;
import com.cineswift.show.internal.repository.ShowRepository;
import com.cineswift.show.internal.service.ShowServiceImpl;
import com.cineswift.theatre.api.dto.AuditoriumResponse;
import com.cineswift.theatre.api.service.AuditoriumService;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import com.cineswift.theatre.api.service.TheatreService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ShowServiceTest {

    @Mock
    private ShowRepository showRepository;

    @Mock
    private ScheduleService scheduleService;

    @Mock
    private TheatreService theatreService;

    @Mock
    private AuditoriumService auditoriumService;

    @Mock
    private MovieReleaseService movieReleaseService;

    @Mock
    private MovieService movieService;

    @Mock
    private ProjectionService projectionService;

    @Mock
    private MovieProjectionService movieProjectionService;

    @Mock
    private ShowMapper showMapper;

    @Mock
    private com.cineswift.show.api.spi.ShowInventoryProvisioner showInventoryProvisioner;

    @Mock
    private Clock clock;

    @InjectMocks
    private ShowServiceImpl showService;

    private final LocalDate showDate = LocalDate.of(2026, 10, 16);
    private final LocalDate friday = LocalDate.of(2026, 10, 16);
    private final LocalDate thursday = LocalDate.of(2026, 10, 22);

    private ScheduleResponse validSchedule;
    private AuditoriumResponse validAuditorium;
    private MovieResponse validMovie;
    private MovieReleaseResponse validRelease;

    @BeforeEach
    void setUp() {
        org.mockito.Mockito.lenient().when(clock.instant()).thenReturn(Instant.parse("2026-10-15T00:00:00Z"));
        org.mockito.Mockito.lenient().when(clock.getZone()).thenReturn(ZoneId.of("Asia/Kolkata"));

        validSchedule = ScheduleResponse.builder()
                .scheduleId(100L)
                .theatreId(10L)
                .fromDate(friday)
                .toDate(thursday)
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build();

        validAuditorium = AuditoriumResponse.builder()
                .auditoriumId(20L)
                .theatreId(10L)
                .build();

        validMovie = MovieResponse.builder()
                .movieId(5L)
                .movieTitle("Valid Movie")
                .movieStatus(MovieStatus.ACTIVE)
                .build();

        validRelease = MovieReleaseResponse.builder()
                .movieId(5L)
                .movieReleaseId(1L)
                .releaseStatus(MovieReleaseStatus.ACTIVE)
                .movieDuration(120) // 2 hours
                .build();
    }

    private void mockValidationChainSuccess() {
        when(scheduleService.getScheduleById(100L)).thenReturn(validSchedule);
        when(auditoriumService.getAuditorium(20L)).thenReturn(validAuditorium);
        when(movieService.getMovieById(5L)).thenReturn(validMovie);
        when(movieReleaseService.getMovieRelease(5L, 1L)).thenReturn(validRelease);
        when(scheduleService.isMovieReleaseScheduled(100L, 5L, 1L)).thenReturn(true);
        when(projectionService.existsById(2L)).thenReturn(true);
        lenient().when(projectionService.isProjectionActive(2L)).thenReturn(true);
        when(movieProjectionService.isProjectionSupportedByMovie(5L, 2L)).thenReturn(true);
    }

    @Test
    @DisplayName("createShow throws ShowDateOutOfScheduleWindowException when date is outside schedule window")
    void showDateOutOfScheduleWindow() {
        mockValidationChainSuccess();

        CreateShowRequest req = CreateShowRequest.builder()
                .scheduleId(100L)
                .auditoriumId(20L)
                .movieId(5L)
                .movieReleaseId(1L)
                .projectionId(2L)
                .showDate(thursday.plusDays(1)) // Outside window
                .showStartTime(LocalTime.of(10, 0))
                .build();

        assertThatThrownBy(() -> showService.createShow(req, 1L, false))
                .isInstanceOf(ShowDateOutOfScheduleWindowException.class);
    }

    @Test
    @DisplayName("createShow throws AuditoriumTheatreMismatchException when auditorium belongs to different theatre")
    void auditoriumTheatreMismatch() {
        when(scheduleService.getScheduleById(100L)).thenReturn(validSchedule);
        AuditoriumResponse wrongAuditorium = AuditoriumResponse.builder()
                .auditoriumId(20L)
                .theatreId(999L) // Mismatch
                .build();
        when(auditoriumService.getAuditorium(20L)).thenReturn(wrongAuditorium);

        CreateShowRequest req = CreateShowRequest.builder()
                .scheduleId(100L)
                .auditoriumId(20L)
                .movieId(5L)
                .movieReleaseId(1L)
                .projectionId(2L)
                .showDate(showDate)
                .showStartTime(LocalTime.of(10, 0))
                .build();

        assertThatThrownBy(() -> showService.createShow(req, 1L, false))
                .isInstanceOf(AuditoriumTheatreMismatchException.class);
    }

    @Test
    @DisplayName("createShow throws MovieReleaseNotScheduledException when movie release is not in schedule")
    void movieReleaseNotScheduled() {
        when(scheduleService.getScheduleById(100L)).thenReturn(validSchedule);
        when(auditoriumService.getAuditorium(20L)).thenReturn(validAuditorium);
        when(movieService.getMovieById(5L)).thenReturn(validMovie);
        when(movieReleaseService.getMovieRelease(5L, 1L)).thenReturn(validRelease);
        when(scheduleService.isMovieReleaseScheduled(100L, 5L, 1L)).thenReturn(false);

        CreateShowRequest req = CreateShowRequest.builder()
                .scheduleId(100L)
                .auditoriumId(20L)
                .movieId(5L)
                .movieReleaseId(1L)
                .projectionId(2L)
                .showDate(showDate)
                .showStartTime(LocalTime.of(10, 0))
                .build();

        assertThatThrownBy(() -> showService.createShow(req, 1L, false))
                .isInstanceOf(MovieReleaseNotScheduledException.class);
    }

    @Test
    @DisplayName("createShow throws ConflictException when schedule is INACTIVE")
    void createShowWithInactiveScheduleThrowsConflict() {
        ScheduleResponse inactiveSched = ScheduleResponse.builder()
                .scheduleId(100L)
                .theatreId(10L)
                .fromDate(friday)
                .toDate(thursday)
                .scheduleStatus(ScheduleStatus.INACTIVE)
                .build();
        when(scheduleService.getScheduleById(100L)).thenReturn(inactiveSched);

        CreateShowRequest req = CreateShowRequest.builder()
                .scheduleId(100L)
                .auditoriumId(20L)
                .movieId(5L)
                .movieReleaseId(1L)
                .projectionId(2L)
                .showDate(showDate)
                .showStartTime(LocalTime.of(10, 0))
                .build();

        assertThatThrownBy(() -> showService.createShow(req, 1L, false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("with status: INACTIVE");
    }

    @Test
    @DisplayName("createShow throws ConflictException when schedule is DRAFT")
    void createShowWithDraftScheduleThrowsConflict() {
        ScheduleResponse draftSched = ScheduleResponse.builder()
                .scheduleId(100L)
                .theatreId(10L)
                .fromDate(friday)
                .toDate(thursday)
                .scheduleStatus(ScheduleStatus.DRAFT)
                .build();
        when(scheduleService.getScheduleById(100L)).thenReturn(draftSched);

        CreateShowRequest req = CreateShowRequest.builder()
                .scheduleId(100L)
                .auditoriumId(20L)
                .movieId(5L)
                .movieReleaseId(1L)
                .projectionId(2L)
                .showDate(showDate)
                .showStartTime(LocalTime.of(10, 0))
                .build();

        assertThatThrownBy(() -> showService.createShow(req, 1L, false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("with status: DRAFT");
    }

    @Test
    @DisplayName("createShow throws ProjectionNotFoundException when projection does not exist")
    void projectionNotFound() {
        when(scheduleService.getScheduleById(100L)).thenReturn(validSchedule);
        when(auditoriumService.getAuditorium(20L)).thenReturn(validAuditorium);
        when(movieService.getMovieById(5L)).thenReturn(validMovie);
        when(movieReleaseService.getMovieRelease(5L, 1L)).thenReturn(validRelease);
        when(scheduleService.isMovieReleaseScheduled(100L, 5L, 1L)).thenReturn(true);
        when(projectionService.existsById(2L)).thenReturn(false);

        CreateShowRequest req = CreateShowRequest.builder()
                .scheduleId(100L)
                .auditoriumId(20L)
                .movieId(5L)
                .movieReleaseId(1L)
                .projectionId(2L)
                .showDate(showDate)
                .showStartTime(LocalTime.of(10, 0))
                .build();

        assertThatThrownBy(() -> showService.createShow(req, 1L, false))
                .isInstanceOf(ProjectionNotFoundException.class);
    }

    @Test
    @DisplayName("createShow throws UnsupportedProjectionException when movie does not support projection")
    void unsupportedProjection() {
        when(scheduleService.getScheduleById(100L)).thenReturn(validSchedule);
        when(auditoriumService.getAuditorium(20L)).thenReturn(validAuditorium);
        when(movieService.getMovieById(5L)).thenReturn(validMovie);
        when(movieReleaseService.getMovieRelease(5L, 1L)).thenReturn(validRelease);
        when(scheduleService.isMovieReleaseScheduled(100L, 5L, 1L)).thenReturn(true);
        when(projectionService.existsById(2L)).thenReturn(true);
        when(movieProjectionService.isProjectionSupportedByMovie(5L, 2L)).thenReturn(false);

        CreateShowRequest req = CreateShowRequest.builder()
                .scheduleId(100L)
                .auditoriumId(20L)
                .movieId(5L)
                .movieReleaseId(1L)
                .projectionId(2L)
                .showDate(showDate)
                .showStartTime(LocalTime.of(10, 0))
                .build();

        assertThatThrownBy(() -> showService.createShow(req, 1L, false))
                .isInstanceOf(UnsupportedProjectionException.class);
    }

    @Test
    @DisplayName("createShow throws ConflictException when projection is inactive")
    void createShow_InactiveProjection_ThrowsConflictException() {
        when(scheduleService.getScheduleById(100L)).thenReturn(validSchedule);
        when(auditoriumService.getAuditorium(20L)).thenReturn(validAuditorium);
        when(movieService.getMovieById(5L)).thenReturn(validMovie);
        when(movieReleaseService.getMovieRelease(5L, 1L)).thenReturn(validRelease);
        when(scheduleService.isMovieReleaseScheduled(100L, 5L, 1L)).thenReturn(true);
        when(projectionService.existsById(2L)).thenReturn(true);
        when(movieProjectionService.isProjectionSupportedByMovie(5L, 2L)).thenReturn(true);
        when(projectionService.isProjectionActive(2L)).thenReturn(false);

        CreateShowRequest req = CreateShowRequest.builder()
                .scheduleId(100L)
                .auditoriumId(20L)
                .movieId(5L)
                .movieReleaseId(1L)
                .projectionId(2L)
                .showDate(showDate)
                .showStartTime(LocalTime.of(10, 0))
                .build();

        assertThatThrownBy(() -> showService.createShow(req, 1L, false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Cannot schedule show with inactive projection: 2");
    }

    @Test
    @DisplayName("Validation precedence: Auditorium mismatch fails before show date window check")
    void validationOrder_AuditoriumMismatchFailsBeforeDateWindow() {
        when(scheduleService.getScheduleById(100L)).thenReturn(validSchedule);
        AuditoriumResponse wrongAuditorium = AuditoriumResponse.builder()
                .auditoriumId(20L)
                .theatreId(999L) // Mismatch
                .build();
        when(auditoriumService.getAuditorium(20L)).thenReturn(wrongAuditorium);

        CreateShowRequest req = CreateShowRequest.builder()
                .scheduleId(100L)
                .auditoriumId(20L)
                .movieId(5L)
                .movieReleaseId(1L)
                .projectionId(2L)
                .showDate(thursday.plusDays(1)) // Also outside window
                .showStartTime(LocalTime.of(10, 0))
                .build();

        assertThatThrownBy(() -> showService.createShow(req, 1L, false))
                .isInstanceOf(AuditoriumTheatreMismatchException.class);
    }

    @Test
    @DisplayName("Validation precedence: MovieRelease not scheduled fails before show date window check")
    void validationOrder_MovieReleaseNotScheduledFailsBeforeDateWindow() {
        when(scheduleService.getScheduleById(100L)).thenReturn(validSchedule);
        when(auditoriumService.getAuditorium(20L)).thenReturn(validAuditorium);
        when(movieService.getMovieById(5L)).thenReturn(validMovie);
        when(movieReleaseService.getMovieRelease(5L, 1L)).thenReturn(validRelease);
        when(scheduleService.isMovieReleaseScheduled(100L, 5L, 1L)).thenReturn(false);

        CreateShowRequest req = CreateShowRequest.builder()
                .scheduleId(100L)
                .auditoriumId(20L)
                .movieId(5L)
                .movieReleaseId(1L)
                .projectionId(2L)
                .showDate(thursday.plusDays(1)) // Also outside window
                .showStartTime(LocalTime.of(10, 0))
                .build();

        assertThatThrownBy(() -> showService.createShow(req, 1L, false))
                .isInstanceOf(MovieReleaseNotScheduledException.class);
    }

    @Test
    @DisplayName("Validation precedence: Projection not found fails before show date window check")
    void validationOrder_ProjectionNotFoundFailsBeforeDateWindow() {
        when(scheduleService.getScheduleById(100L)).thenReturn(validSchedule);
        when(auditoriumService.getAuditorium(20L)).thenReturn(validAuditorium);
        when(movieService.getMovieById(5L)).thenReturn(validMovie);
        when(movieReleaseService.getMovieRelease(5L, 1L)).thenReturn(validRelease);
        when(scheduleService.isMovieReleaseScheduled(100L, 5L, 1L)).thenReturn(true);
        when(projectionService.existsById(2L)).thenReturn(false);

        CreateShowRequest req = CreateShowRequest.builder()
                .scheduleId(100L)
                .auditoriumId(20L)
                .movieId(5L)
                .movieReleaseId(1L)
                .projectionId(2L)
                .showDate(thursday.plusDays(1)) // Also outside window
                .showStartTime(LocalTime.of(10, 0))
                .build();

        assertThatThrownBy(() -> showService.createShow(req, 1L, false))
                .isInstanceOf(ProjectionNotFoundException.class);
    }

    @Test
    @DisplayName("Validation precedence: Unsupported projection format fails before show date window check")
    void validationOrder_UnsupportedProjectionFailsBeforeDateWindow() {
        when(scheduleService.getScheduleById(100L)).thenReturn(validSchedule);
        when(auditoriumService.getAuditorium(20L)).thenReturn(validAuditorium);
        when(movieService.getMovieById(5L)).thenReturn(validMovie);
        when(movieReleaseService.getMovieRelease(5L, 1L)).thenReturn(validRelease);
        when(scheduleService.isMovieReleaseScheduled(100L, 5L, 1L)).thenReturn(true);
        when(projectionService.existsById(2L)).thenReturn(true);
        when(movieProjectionService.isProjectionSupportedByMovie(5L, 2L)).thenReturn(false);

        CreateShowRequest req = CreateShowRequest.builder()
                .scheduleId(100L)
                .auditoriumId(20L)
                .movieId(5L)
                .movieReleaseId(1L)
                .projectionId(2L)
                .showDate(thursday.plusDays(1)) // Also outside window
                .showStartTime(LocalTime.of(10, 0))
                .build();

        assertThatThrownBy(() -> showService.createShow(req, 1L, false))
                .isInstanceOf(UnsupportedProjectionException.class);
    }

    @Test
    @DisplayName("Validation precedence: Inactive projection fails before show date window check")
    void validationOrder_InactiveProjectionFailsBeforeDateWindow() {
        when(scheduleService.getScheduleById(100L)).thenReturn(validSchedule);
        when(auditoriumService.getAuditorium(20L)).thenReturn(validAuditorium);
        when(movieService.getMovieById(5L)).thenReturn(validMovie);
        when(movieReleaseService.getMovieRelease(5L, 1L)).thenReturn(validRelease);
        when(scheduleService.isMovieReleaseScheduled(100L, 5L, 1L)).thenReturn(true);
        when(projectionService.existsById(2L)).thenReturn(true);
        when(movieProjectionService.isProjectionSupportedByMovie(5L, 2L)).thenReturn(true);
        when(projectionService.isProjectionActive(2L)).thenReturn(false);

        CreateShowRequest req = CreateShowRequest.builder()
                .scheduleId(100L)
                .auditoriumId(20L)
                .movieId(5L)
                .movieReleaseId(1L)
                .projectionId(2L)
                .showDate(thursday.plusDays(1)) // Also outside window
                .showStartTime(LocalTime.of(10, 0))
                .build();

        assertThatThrownBy(() -> showService.createShow(req, 1L, false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Cannot schedule show with inactive projection: 2");
    }

    // ==========================================
    // OVERLAP MATRIX TESTS
    // ==========================================

    @Test
    @DisplayName("Overlap: Partial overlap (10:00-12:00 vs 11:00-13:00) throws ShowTimeConflictException")
    void partialOverlapThrows() {
        mockValidationChainSuccess();

        Show existing = Show.builder()
                .showId(201L)
                .auditoriumId(20L)
                .movieId(5L)
                .movieReleaseId(1L)
                .showDate(showDate)
                .showStartTime(LocalTime.of(11, 0))
                .showStatus(ShowStatus.SCHEDULED)
                .build();

        when(showRepository.findByAuditoriumIdAndShowStatusNotAndShowDateBetween(
                eq(20L), eq(ShowStatus.CANCELLED), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(List.of(existing));

        CreateShowRequest req = CreateShowRequest.builder()
                .scheduleId(100L)
                .auditoriumId(20L)
                .movieId(5L)
                .movieReleaseId(1L)
                .projectionId(2L)
                .showDate(showDate)
                .showStartTime(LocalTime.of(10, 0)) // 10:00 - 12:00 overlaps 11:00 - 13:00
                .build();

        assertThatThrownBy(() -> showService.createShow(req, 1L, false))
                .isInstanceOf(ShowTimeConflictException.class);
    }

    @Test
    @DisplayName("Overlap: Identical interval (10:00-12:00 vs 10:00-12:00) throws ShowTimeConflictException")
    void identicalIntervalThrows() {
        mockValidationChainSuccess();

        Show existing = Show.builder()
                .showId(202L)
                .auditoriumId(20L)
                .movieId(5L)
                .movieReleaseId(1L)
                .showDate(showDate)
                .showStartTime(LocalTime.of(10, 0))
                .showStatus(ShowStatus.SCHEDULED)
                .build();

        when(showRepository.findByAuditoriumIdAndShowStatusNotAndShowDateBetween(
                eq(20L), eq(ShowStatus.CANCELLED), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(List.of(existing));

        CreateShowRequest req = CreateShowRequest.builder()
                .scheduleId(100L)
                .auditoriumId(20L)
                .movieId(5L)
                .movieReleaseId(1L)
                .projectionId(2L)
                .showDate(showDate)
                .showStartTime(LocalTime.of(10, 0))
                .build();

        assertThatThrownBy(() -> showService.createShow(req, 1L, false))
                .isInstanceOf(ShowTimeConflictException.class);
    }

    @Test
    @DisplayName("Overlap: Candidate contains existing (10:00-14:00 vs 11:00-13:00) throws ShowTimeConflictException")
    void candidateContainsExistingThrows() {
        mockValidationChainSuccess();

        Show existing = Show.builder()
                .showId(203L)
                .auditoriumId(20L)
                .movieId(5L)
                .movieReleaseId(1L)
                .showDate(showDate)
                .showStartTime(LocalTime.of(11, 0))
                .showStatus(ShowStatus.SCHEDULED)
                .build();

        when(showRepository.findByAuditoriumIdAndShowStatusNotAndShowDateBetween(
                eq(20L), eq(ShowStatus.CANCELLED), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(List.of(existing));

        // Let candidate be 240 mins (10:00 to 14:00)
        MovieReleaseResponse longRelease = MovieReleaseResponse.builder()
                .movieId(5L)
                .movieReleaseId(1L)
                .releaseStatus(MovieReleaseStatus.ACTIVE)
                .movieDuration(240)
                .build();
        when(movieReleaseService.getMovieRelease(5L, 1L)).thenReturn(longRelease);

        CreateShowRequest req = CreateShowRequest.builder()
                .scheduleId(100L)
                .auditoriumId(20L)
                .movieId(5L)
                .movieReleaseId(1L)
                .projectionId(2L)
                .showDate(showDate)
                .showStartTime(LocalTime.of(10, 0))
                .build();

        assertThatThrownBy(() -> showService.createShow(req, 1L, false))
                .isInstanceOf(ShowTimeConflictException.class);
    }

    @Test
    @DisplayName("Overlap: 1-minute overlap (10:00-12:00 vs 11:59-13:59) throws ShowTimeConflictException")
    void oneMinuteOverlapThrows() {
        mockValidationChainSuccess();

        Show existing = Show.builder()
                .showId(204L)
                .auditoriumId(20L)
                .movieId(5L)
                .movieReleaseId(1L)
                .showDate(showDate)
                .showStartTime(LocalTime.of(11, 59))
                .showStatus(ShowStatus.SCHEDULED)
                .build();

        when(showRepository.findByAuditoriumIdAndShowStatusNotAndShowDateBetween(
                eq(20L), eq(ShowStatus.CANCELLED), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(List.of(existing));

        CreateShowRequest req = CreateShowRequest.builder()
                .scheduleId(100L)
                .auditoriumId(20L)
                .movieId(5L)
                .movieReleaseId(1L)
                .projectionId(2L)
                .showDate(showDate)
                .showStartTime(LocalTime.of(10, 0))
                .build();

        assertThatThrownBy(() -> showService.createShow(req, 1L, false))
                .isInstanceOf(ShowTimeConflictException.class);
    }

    @Test
    @DisplayName("Allowed: Exact boundary touching before (candidateEnd == existingStart: 10:00-12:00 and 12:00-14:00) succeeds")
    void boundaryTouchingBeforeAllowed() {
        mockValidationChainSuccess();

        Show existing = Show.builder()
                .showId(205L)
                .auditoriumId(20L)
                .movieId(5L)
                .movieReleaseId(1L)
                .showDate(showDate)
                .showStartTime(LocalTime.of(12, 0)) // Exactly starts when candidate ends
                .showStatus(ShowStatus.SCHEDULED)
                .build();

        when(showRepository.findByAuditoriumIdAndShowStatusNotAndShowDateBetween(
                eq(20L), eq(ShowStatus.CANCELLED), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(List.of(existing));

        Show saved = Show.builder().showId(300L).showStatus(ShowStatus.SCHEDULED).build();
        when(showRepository.save(any(Show.class))).thenReturn(saved);
        when(showMapper.toResponse(saved)).thenReturn(ShowResponse.builder().showId(300L).build());

        CreateShowRequest req = CreateShowRequest.builder()
                .scheduleId(100L)
                .auditoriumId(20L)
                .movieId(5L)
                .movieReleaseId(1L)
                .projectionId(2L)
                .showDate(showDate)
                .showStartTime(LocalTime.of(10, 0)) // 10:00 - 12:00
                .build();

        ShowResponse actual = showService.createShow(req, 1L, false);
        assertThat(actual.getShowId()).isEqualTo(300L);
    }

    @Test
    @DisplayName("Allowed: Exact boundary touching after (candidateStart == existingEnd: 12:00-14:00 and 10:00-12:00) succeeds")
    void boundaryTouchingAfterAllowed() {
        mockValidationChainSuccess();

        Show existing = Show.builder()
                .showId(206L)
                .auditoriumId(20L)
                .movieId(5L)
                .movieReleaseId(1L)
                .showDate(showDate)
                .showStartTime(LocalTime.of(10, 0)) // 10:00 - 12:00
                .showStatus(ShowStatus.SCHEDULED)
                .build();

        when(showRepository.findByAuditoriumIdAndShowStatusNotAndShowDateBetween(
                eq(20L), eq(ShowStatus.CANCELLED), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(List.of(existing));

        Show saved = Show.builder().showId(301L).showStatus(ShowStatus.SCHEDULED).build();
        when(showRepository.save(any(Show.class))).thenReturn(saved);
        when(showMapper.toResponse(saved)).thenReturn(ShowResponse.builder().showId(301L).build());

        CreateShowRequest req = CreateShowRequest.builder()
                .scheduleId(100L)
                .auditoriumId(20L)
                .movieId(5L)
                .movieReleaseId(1L)
                .projectionId(2L)
                .showDate(showDate)
                .showStartTime(LocalTime.of(12, 0)) // Exactly starts when existing ends
                .build();

        ShowResponse actual = showService.createShow(req, 1L, false);
        assertThat(actual.getShowId()).isEqualTo(301L);
    }

    @Test
    @DisplayName("Allowed: Existing show with CANCELLED status is ignored")
    void cancelledExistingShowIgnored() {
        mockValidationChainSuccess();

        Show cancelled = Show.builder()
                .showId(207L)
                .auditoriumId(20L)
                .movieId(5L)
                .movieReleaseId(1L)
                .showDate(showDate)
                .showStartTime(LocalTime.of(10, 0))
                .showStatus(ShowStatus.CANCELLED)
                .build();

        when(showRepository.findByAuditoriumIdAndShowStatusNotAndShowDateBetween(
                eq(20L), eq(ShowStatus.CANCELLED), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(List.of(cancelled));

        Show saved = Show.builder().showId(302L).showStatus(ShowStatus.SCHEDULED).build();
        when(showRepository.save(any(Show.class))).thenReturn(saved);
        when(showMapper.toResponse(saved)).thenReturn(ShowResponse.builder().showId(302L).build());

        CreateShowRequest req = CreateShowRequest.builder()
                .scheduleId(100L)
                .auditoriumId(20L)
                .movieId(5L)
                .movieReleaseId(1L)
                .projectionId(2L)
                .showDate(showDate)
                .showStartTime(LocalTime.of(10, 0))
                .build();

        ShowResponse actual = showService.createShow(req, 1L, false);
        assertThat(actual.getShowId()).isEqualTo(302L);
    }

    @Test
    @DisplayName("Overlap: Cross-midnight show from yesterday ending today conflicts")
    void crossMidnightPreviousDayShowConflicts() {
        mockValidationChainSuccess();

        // Yesterday 23:00 + 120 mins ends Today 01:00
        Show yesterdayShow = Show.builder()
                .showId(208L)
                .auditoriumId(20L)
                .movieId(5L)
                .movieReleaseId(1L)
                .showDate(showDate.minusDays(1))
                .showStartTime(LocalTime.of(23, 0))
                .showStatus(ShowStatus.SCHEDULED)
                .build();

        when(showRepository.findByAuditoriumIdAndShowStatusNotAndShowDateBetween(
                eq(20L), eq(ShowStatus.CANCELLED), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(List.of(yesterdayShow));

        // Candidate today at 00:30 overlaps with yesterday's show ending at 01:00
        CreateShowRequest req = CreateShowRequest.builder()
                .scheduleId(100L)
                .auditoriumId(20L)
                .movieId(5L)
                .movieReleaseId(1L)
                .projectionId(2L)
                .showDate(showDate)
                .showStartTime(LocalTime.of(0, 30))
                .build();

        assertThatThrownBy(() -> showService.createShow(req, 1L, false))
                .isInstanceOf(ShowTimeConflictException.class);
    }

    @Test
    @DisplayName("Self-exclusion: updateShow excludes current showId from conflict check")
    void updateShowSelfExclusionAllowed() {
        mockValidationChainSuccess();

        Show currentShow = Show.builder()
                .showId(300L)
                .scheduleId(100L)
                .auditoriumId(20L)
                .movieId(5L)
                .movieReleaseId(1L)
                .projectionId(2L)
                .showDate(showDate)
                .showStartTime(LocalTime.of(10, 0))
                .showStatus(ShowStatus.SCHEDULED)
                .build();

        when(showRepository.findById(300L)).thenReturn(Optional.of(currentShow));
        when(showRepository.findByAuditoriumIdAndShowStatusNotAndShowDateBetween(
                eq(20L), eq(ShowStatus.CANCELLED), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(List.of(currentShow));
        when(showRepository.save(currentShow)).thenReturn(currentShow);
        when(showMapper.toResponse(currentShow)).thenReturn(ShowResponse.builder().showId(300L).build());

        UpdateShowRequest updateReq = UpdateShowRequest.builder()
                .scheduleId(100L)
                .auditoriumId(20L)
                .movieId(5L)
                .movieReleaseId(1L)
                .projectionId(2L)
                .showDate(showDate)
                .showStartTime(LocalTime.of(10, 0))
                .showStatus(ShowStatus.SCHEDULED)
                .build();

        ShowResponse response = showService.updateShow(300L, updateReq, 1L, false);

        assertThat(response.getShowId()).isEqualTo(300L);
        assertThat(currentShow.getShowStatus()).isEqualTo(ShowStatus.SCHEDULED);
    }
}
