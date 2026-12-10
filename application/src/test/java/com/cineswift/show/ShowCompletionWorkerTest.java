package com.cineswift.show;

import com.cineswift.movie.internal.model.Certificate;
import com.cineswift.movie.internal.model.Language;
import com.cineswift.movie.internal.model.Movie;
import com.cineswift.movie.internal.model.MovieProjection;
import com.cineswift.movie.internal.model.MovieProjectionId;
import com.cineswift.movie.internal.model.MovieRelease;
import com.cineswift.movie.internal.model.MovieReleaseId;
import com.cineswift.movie.internal.model.Projection;
import com.cineswift.movie.internal.repository.CertificateRepository;
import com.cineswift.movie.internal.repository.LanguageRepository;
import com.cineswift.movie.internal.repository.MovieProjectionRepository;
import com.cineswift.movie.internal.repository.MovieReleaseRepository;
import com.cineswift.movie.internal.repository.MovieRepository;
import com.cineswift.movie.internal.repository.ProjectionRepository;
import com.cineswift.schedule.api.model.ScheduleStatus;
import com.cineswift.schedule.internal.model.Schedule;
import com.cineswift.schedule.internal.model.ScheduleMovieRelease;
import com.cineswift.schedule.internal.model.ScheduleMovieReleaseId;
import com.cineswift.schedule.internal.repository.ScheduleMovieReleaseRepository;
import com.cineswift.schedule.internal.repository.ScheduleRepository;
import com.cineswift.show.api.model.ShowStatus;
import com.cineswift.show.internal.model.Show;
import com.cineswift.show.internal.repository.ShowRepository;
import com.cineswift.show.internal.service.ShowCompletionProcessor;
import com.cineswift.show.internal.service.ShowCompletionWorker;
import com.cineswift.test.util.TestFixtureRegistry;
import com.cineswift.theatre.api.model.TheatreStatus;
import com.cineswift.theatre.internal.model.Auditorium;
import com.cineswift.theatre.internal.model.Theatre;
import com.cineswift.theatre.internal.repository.AuditoriumRepository;
import com.cineswift.theatre.internal.repository.TheatreRepository;
import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
import com.cineswift.user.internal.model.User;
import com.cineswift.user.internal.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@SpringBootTest
class ShowCompletionWorkerTest {

    @Autowired
    private ShowCompletionWorker showCompletionWorker;

    @Autowired
    private ShowCompletionProcessor showCompletionProcessor;

    @MockitoSpyBean
    private ShowRepository showRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TheatreRepository theatreRepository;

    @Autowired
    private AuditoriumRepository auditoriumRepository;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private LanguageRepository languageRepository;

    @Autowired
    private CertificateRepository certificateRepository;

    @Autowired
    private ProjectionRepository projectionRepository;

    @Autowired
    private MovieProjectionRepository movieProjectionRepository;

    @Autowired
    private MovieReleaseRepository movieReleaseRepository;

    @Autowired
    private ScheduleRepository scheduleRepository;

    @Autowired
    private ScheduleMovieReleaseRepository scheduleMovieReleaseRepository;

    @Autowired
    private Clock clock;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;
    private Long scheduleId;
    private Long movieId;
    private Long releaseId;
    private Long auditoriumId;
    private Long projectionId;

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();
        String uid = UUID.randomUUID().toString().substring(0, 8);

        User host = userRepository.save(User.builder()
                .userFullName("Comp Host " + uid)
                .userEmail("comp_host_" + uid + "@test.com")
                .userDob(LocalDate.of(1990, 1, 1))
                .passwordHash("hash")
                .userRole(UserRole.HOST)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(host.getUserId());

        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Comp Cine " + uid)
                .theatreStatus(TheatreStatus.ACTIVE)
                .city("BLR")
                .state("KA")
                .locality("Loc")
                .addressLine("Line")
                .pincode("560001")
                .theatreLatitude(12.9)
                .theatreLongitude(77.6)
                .ownerUserId(host.getUserId())
                .build());
        registry.registerTheatre(theatre.getTheatreId());

        Auditorium auditorium = auditoriumRepository.save(Auditorium.builder()
                .theatre(theatre)
                .auditoriumName("Audi Comp " + uid)
                .rows(10)
                .columns(10)
                .build());
        registry.registerAuditorium(auditorium.getAuditoriumId());
        auditoriumId = auditorium.getAuditoriumId();

        Language language = languageRepository.save(Language.builder()
                .languageName("Lang " + uid)
                .build());
        registry.registerLanguage(language.getLanguageId());

        Certificate certificate = certificateRepository.save(Certificate.builder()
                .certificateSymbol("U " + uid)
                .certificateDescription("Universal")
                .build());
        registry.registerCertificate(certificate.getCertificateId());

        Movie movie = movieRepository.save(Movie.builder()
                .movieTitle("Movie " + uid)
                .movieDescription("Desc")
                .build());
        registry.registerMovie(movie.getMovieId());
        movieId = movie.getMovieId();

        Projection projection = projectionRepository.save(Projection.builder()
                .projectionName("Proj " + uid)
                .build());
        registry.registerProjection(projection.getProjectionId());
        projectionId = projection.getProjectionId();

        movieProjectionRepository.save(MovieProjection.builder()
                .id(new MovieProjectionId(movieId, projectionId))
                .movie(movie)
                .projection(projection)
                .build());
        registry.registerMovieProjection(movieId, projectionId);

        releaseId = 1L;
        // duration = 120 minutes
        MovieRelease movieRelease = movieReleaseRepository.save(MovieRelease.builder()
                .id(new MovieReleaseId(movieId, releaseId))
                .movie(movie)
                .language(language)
                .certificate(certificate)
                .movieDuration(120)
                .releaseDate(LocalDate.of(2026, 9, 1))
                .build());
        registry.registerMovieRelease(movieId, releaseId);

        LocalDate currentDate = LocalDate.now(clock);
        LocalDate friday = currentDate.minusWeeks(1);
        LocalDate thursday = friday.plusDays(6);

        Schedule schedule = scheduleRepository.save(Schedule.builder()
                .theatreId(theatre.getTheatreId())
                .fromDate(friday)
                .toDate(thursday)
                .bookingStartDate(friday.minusDays(5))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        registry.registerSchedule(schedule.getScheduleId());
        scheduleId = schedule.getScheduleId();

        scheduleMovieReleaseRepository.save(ScheduleMovieRelease.builder()
                .id(new ScheduleMovieReleaseId(scheduleId, movieId, releaseId))
                .schedule(schedule)
                .build());
        registry.registerScheduleMovieRelease(scheduleId, movieId, releaseId);
    }

    @AfterEach
    void tearDown() {
        try {
            Mockito.reset(showRepository);
        } finally {
            if (registry != null) {
                registry.cleanUp();
            }
        }
    }

    @Test
    @DisplayName("Task 7: Worker completes ended shows (start + duration <= currentDateTime) and preserves ongoing/future/cancelled shows")
    void testWorkerCompletesEndedShowsAndPreservesOthers() {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate today = now.toLocalDate();
        LocalTime currentTime = now.toLocalTime();

        // 1. Ended show: started 3 hours ago (duration 2 hours -> ended 1 hour ago)
        Show endedShow = showRepository.save(Show.builder()
                .scheduleId(scheduleId)
                .movieId(movieId)
                .movieReleaseId(releaseId)
                .auditoriumId(auditoriumId)
                .projectionId(projectionId)
                .showDate(today)
                .showStartTime(currentTime.minusHours(3))
                .showStatus(ShowStatus.SCHEDULED)
                .build());
        registry.registerShow(endedShow.getShowId());

        // 2. In-progress show: started 1 hour ago (duration 2 hours -> ends 1 hour from now)
        Show inProgressShow = showRepository.save(Show.builder()
                .scheduleId(scheduleId)
                .movieId(movieId)
                .movieReleaseId(releaseId)
                .auditoriumId(auditoriumId)
                .projectionId(projectionId)
                .showDate(today)
                .showStartTime(currentTime.minusHours(1))
                .showStatus(ShowStatus.SCHEDULED)
                .build());
        registry.registerShow(inProgressShow.getShowId());

        // 3. Cancelled show in past: should remain CANCELLED
        Show cancelledShow = showRepository.save(Show.builder()
                .scheduleId(scheduleId)
                .movieId(movieId)
                .movieReleaseId(releaseId)
                .auditoriumId(auditoriumId)
                .projectionId(projectionId)
                .showDate(today)
                .showStartTime(currentTime.minusHours(4))
                .showStatus(ShowStatus.CANCELLED)
                .cancellationReason("Host cancelled")
                .build());
        registry.registerShow(cancelledShow.getShowId());

        // Run worker batch
        int completedCount = showCompletionWorker.completePastShowsBatch();
        assertThat(completedCount).isGreaterThanOrEqualTo(1);

        // Verify ended show is COMPLETED
        assertThat(showRepository.findById(endedShow.getShowId()).orElseThrow().getShowStatus())
                .isEqualTo(ShowStatus.COMPLETED);

        // Verify in-progress show is NOT completed (still SCHEDULED)
        assertThat(showRepository.findById(inProgressShow.getShowId()).orElseThrow().getShowStatus())
                .isEqualTo(ShowStatus.SCHEDULED);

        // Verify cancelled show is untouched
        Show refreshedCancelled = showRepository.findById(cancelledShow.getShowId()).orElseThrow();
        assertThat(refreshedCancelled.getShowStatus()).isEqualTo(ShowStatus.CANCELLED);
        assertThat(refreshedCancelled.getCancellationReason()).isEqualTo("Host cancelled");
    }

    @Test
    @DisplayName("Task 7: Keyset pagination advances past skipped in-progress shows to avoid starvation")
    void testKeysetPaginationAdvancesPastSkippedShows() {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate today = now.toLocalDate();
        LocalTime currentTime = now.toLocalTime();

        // Show 1: In progress (started 30 mins ago) - skipped by processor
        Show inProgress = showRepository.save(Show.builder()
                .scheduleId(scheduleId)
                .movieId(movieId)
                .movieReleaseId(releaseId)
                .auditoriumId(auditoriumId)
                .projectionId(projectionId)
                .showDate(today)
                .showStartTime(currentTime.minusMinutes(30))
                .showStatus(ShowStatus.SCHEDULED)
                .build());
        registry.registerShow(inProgress.getShowId());

        // Show 2: Ended (started 4 hours ago) - must be reached and completed
        Show ended = showRepository.save(Show.builder()
                .scheduleId(scheduleId)
                .movieId(movieId)
                .movieReleaseId(releaseId)
                .auditoriumId(auditoriumId)
                .projectionId(projectionId)
                .showDate(today)
                .showStartTime(currentTime.minusHours(4))
                .showStatus(ShowStatus.SCHEDULED)
                .build());
        registry.registerShow(ended.getShowId());

        int completed = showCompletionWorker.completePastShowsBatch();
        assertThat(completed).isGreaterThanOrEqualTo(1);

        assertThat(showRepository.findById(inProgress.getShowId()).orElseThrow().getShowStatus())
                .isEqualTo(ShowStatus.SCHEDULED);
        assertThat(showRepository.findById(ended.getShowId()).orElseThrow().getShowStatus())
                .isEqualTo(ShowStatus.COMPLETED);
    }

    @Test
    @DisplayName("Section 1 & 5: Worker processes beyond 250 skipped in-progress shows to complete trailing eligible show without starvation")
    void testWorkerProcessesBeyond250SkippedInProgressShowsWithoutStarvation() {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate today = now.toLocalDate();
        LocalTime currentTime = now.toLocalTime();

        List<Show> inProgressShows = new ArrayList<>(260);
        for (int i = 0; i < 260; i++) {
            inProgressShows.add(Show.builder()
                    .scheduleId(scheduleId)
                    .movieId(movieId)
                    .movieReleaseId(releaseId)
                    .auditoriumId(auditoriumId)
                    .projectionId(projectionId)
                    .showDate(today)
                    .showStartTime(currentTime.minusMinutes(30))
                    .showStatus(ShowStatus.SCHEDULED)
                    .build());
        }
        List<Show> savedInProgress = showRepository.saveAllAndFlush(inProgressShows);
        List<Long> inProgressIds = savedInProgress.stream().map(Show::getShowId).toList();
        registry.registerShows(inProgressIds);

        Show trailingEnded = showRepository.saveAndFlush(Show.builder()
                .scheduleId(scheduleId)
                .movieId(movieId)
                .movieReleaseId(releaseId)
                .auditoriumId(auditoriumId)
                .projectionId(projectionId)
                .showDate(today)
                .showStartTime(currentTime.minusHours(4))
                .showStatus(ShowStatus.SCHEDULED)
                .build());
        registry.registerShow(trailingEnded.getShowId());

        int completed = showCompletionWorker.completePastShowsBatch(50);
        assertThat(completed).isEqualTo(1);
        assertThat(showRepository.findById(trailingEnded.getShowId()).orElseThrow().getShowStatus())
                .isEqualTo(ShowStatus.COMPLETED);
        assertThat(showRepository.findById(inProgressIds.getFirst()).orElseThrow().getShowStatus())
                .isEqualTo(ShowStatus.SCHEDULED);
        assertThat(showRepository.findById(inProgressIds.getLast()).orElseThrow().getShowStatus())
                .isEqualTo(ShowStatus.SCHEDULED);

        // No duplicate processing on subsequent run
        assertThat(showCompletionWorker.completePastShowsBatch(50)).isZero();
    }

    @Test
    @DisplayName("Section 5: Multiple keyset pages complete all eligible shows across page boundaries without duplicates or misses")
    void testWorkerCompletesMultipleKeysetPagesWithoutMissOrDuplicate() {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate today = now.toLocalDate();
        LocalTime endedStart = now.toLocalTime().minusHours(4);

        List<Show> batchShows = new ArrayList<>(65);
        for (int i = 0; i < 65; i++) {
            batchShows.add(Show.builder()
                    .scheduleId(scheduleId)
                    .movieId(movieId)
                    .movieReleaseId(releaseId)
                    .auditoriumId(auditoriumId)
                    .projectionId(projectionId)
                    .showDate(today)
                    .showStartTime(endedStart)
                    .showStatus(ShowStatus.SCHEDULED)
                    .build());
        }
        List<Show> saved = showRepository.saveAllAndFlush(batchShows);
        List<Long> ids = saved.stream().map(Show::getShowId).toList();
        registry.registerShows(ids);

        int completed = showCompletionWorker.completePastShowsBatch(70);
        assertThat(completed).isEqualTo(65);
        assertThat(showRepository.findAllById(ids))
                .hasSize(65)
                .allMatch(s -> s.getShowStatus() == ShowStatus.COMPLETED);

        assertThat(showCompletionWorker.completePastShowsBatch(70)).isZero();
    }

    @Test
    @DisplayName("Section 5: Processing exception rolls back only failing show (REQUIRES_NEW) and cursor advances to complete later shows")
    void testWorkerExceptionIsolationAndCursorAdvancement() {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate today = now.toLocalDate();
        LocalTime endedStart = now.toLocalTime().minusHours(4);

        Show showBefore = showRepository.saveAndFlush(Show.builder()
                .scheduleId(scheduleId)
                .movieId(movieId)
                .movieReleaseId(releaseId)
                .auditoriumId(auditoriumId)
                .projectionId(projectionId)
                .showDate(today)
                .showStartTime(endedStart)
                .showStatus(ShowStatus.SCHEDULED)
                .build());
        Show failingShow = showRepository.saveAndFlush(Show.builder()
                .scheduleId(scheduleId)
                .movieId(movieId)
                .movieReleaseId(releaseId)
                .auditoriumId(auditoriumId)
                .projectionId(projectionId)
                .showDate(today)
                .showStartTime(endedStart)
                .showStatus(ShowStatus.SCHEDULED)
                .build());
        Show showAfter = showRepository.saveAndFlush(Show.builder()
                .scheduleId(scheduleId)
                .movieId(movieId)
                .movieReleaseId(releaseId)
                .auditoriumId(auditoriumId)
                .projectionId(projectionId)
                .showDate(today)
                .showStartTime(endedStart)
                .showStatus(ShowStatus.SCHEDULED)
                .build());
        registry.registerShows(List.of(showBefore.getShowId(), failingShow.getShowId(), showAfter.getShowId()));

        doThrow(new RuntimeException("Simulated persistence failure for failingShow"))
                .when(showRepository)
                .save(argThat(s -> s != null && failingShow.getShowId().equals(s.getShowId())));

        int completed = showCompletionWorker.completePastShowsBatch(50);
        assertThat(completed).isEqualTo(2);

        assertThat(showRepository.findById(showBefore.getShowId()).orElseThrow().getShowStatus())
                .isEqualTo(ShowStatus.COMPLETED);
        assertThat(showRepository.findById(failingShow.getShowId()).orElseThrow().getShowStatus())
                .isEqualTo(ShowStatus.SCHEDULED);
        assertThat(showRepository.findById(showAfter.getShowId()).orElseThrow().getShowStatus())
                .isEqualTo(ShowStatus.COMPLETED);
    }

    @Test
    @DisplayName("Worker returns 0 and never queries candidates when limit <= 0")
    void testWorkerReturnsZeroAndDoesNotQueryWhenLimitIsZeroOrNegative() {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate today = now.toLocalDate();
        LocalTime endedStart = now.toLocalTime().minusHours(4);

        Show endedShow = showRepository.saveAndFlush(Show.builder()
                .scheduleId(scheduleId)
                .movieId(movieId)
                .movieReleaseId(releaseId)
                .auditoriumId(auditoriumId)
                .projectionId(projectionId)
                .showDate(today)
                .showStartTime(endedStart)
                .showStatus(ShowStatus.SCHEDULED)
                .build());
        registry.registerShow(endedShow.getShowId());

        assertThat(showCompletionWorker.completePastShowsBatch(0)).isZero();
        assertThat(showCompletionWorker.completePastShowsBatch(-5)).isZero();

        verify(showRepository, never()).findCandidateShowIdsForCompletionKeyset(any(), any(), any(), any(), any());
        assertThat(showRepository.findById(endedShow.getShowId()).orElseThrow().getShowStatus())
                .isEqualTo(ShowStatus.SCHEDULED);
    }
}
