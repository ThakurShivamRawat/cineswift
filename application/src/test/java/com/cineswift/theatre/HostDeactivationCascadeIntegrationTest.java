package com.cineswift.theatre;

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
import com.cineswift.theatre.api.model.AuditoriumStatus;
import com.cineswift.theatre.api.model.SeatStatus;
import com.cineswift.theatre.api.model.SectionStatus;
import com.cineswift.theatre.api.model.TheatreStatus;
import com.cineswift.theatre.api.service.TheatreService;
import com.cineswift.theatre.internal.model.Auditorium;
import com.cineswift.theatre.internal.model.Seat;
import com.cineswift.theatre.internal.model.Section;
import com.cineswift.theatre.internal.model.Theatre;
import com.cineswift.theatre.internal.repository.AuditoriumRepository;
import com.cineswift.theatre.internal.repository.SeatRepository;
import com.cineswift.theatre.internal.repository.SectionRepository;
import com.cineswift.theatre.internal.repository.TheatreRepository;
import com.cineswift.user.api.event.HostAccountDeactivatedEvent;
import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
import com.cineswift.user.api.service.UserService;
import com.cineswift.user.internal.model.User;
import com.cineswift.user.internal.repository.UserRepository;
import com.cineswift.test.util.TestFixtureRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Import(HostDeactivationCascadeIntegrationTest.TestConfig.class)
class HostDeactivationCascadeIntegrationTest {

    @Autowired
    private UserService userService;

    @Autowired
    private TheatreService theatreService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TheatreRepository theatreRepository;

    @Autowired
    private AuditoriumRepository auditoriumRepository;

    @Autowired
    private SectionRepository sectionRepository;

    @Autowired
    private SeatRepository seatRepository;

    @Autowired
    private ScheduleRepository scheduleRepository;

    @Autowired
    private ShowRepository showRepository;

    @Autowired
    private java.time.Clock clock;

    @Autowired
    private PasswordEncoder passwordEncoder;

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
    private ScheduleMovieReleaseRepository scheduleMovieReleaseRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @TestConfiguration
    static class TestConfig {
        @Bean
        public FailureSimulationEventListener failureSimulationEventListener() {
            return new FailureSimulationEventListener();
        }
    }

    static class FailureSimulationEventListener {
        static volatile boolean simulateFailure = false;

        @EventListener
        @Order(Ordered.HIGHEST_PRECEDENCE)
        public void onHostAccountDeactivated(HostAccountDeactivatedEvent event) {
            if (simulateFailure) {
                throw new RuntimeException("Simulated cascade failure for test");
            }
        }
    }

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private TestFixtureRegistry registry;

    @BeforeEach
    void setUp() {
        FailureSimulationEventListener.simulateFailure = false;
        this.registry = registryProvider.getIfAvailable();
    }

    @AfterEach
    void tearDown() {
        FailureSimulationEventListener.simulateFailure = false;
        if (registry != null) {
            if (!registry.getUserIds().isEmpty()) {
                List<Long> theatreIds = jdbcTemplate.queryForList(
                        "SELECT theatre_id FROM theatres WHERE owner_user_id IN (" +
                                String.join(",", registry.getUserIds().stream().map(String::valueOf).toList()) + ")",
                        Long.class
                );
                registry.registerTheatres(theatreIds);
            }
            if (!registry.getTheatreIds().isEmpty()) {
                List<Long> audiIds = jdbcTemplate.queryForList(
                        "SELECT auditorium_id FROM auditoriums WHERE theatre_id IN (" +
                                String.join(",", registry.getTheatreIds().stream().map(String::valueOf).toList()) + ")",
                        Long.class
                );
                registry.registerAuditoriums(audiIds);
                List<Long> scheduleIds = jdbcTemplate.queryForList(
                        "SELECT schedule_id FROM schedules WHERE theatre_id IN (" +
                                String.join(",", registry.getTheatreIds().stream().map(String::valueOf).toList()) + ")",
                        Long.class
                );
                registry.registerSchedules(scheduleIds);
            }
            if (!registry.getScheduleIds().isEmpty()) {
                List<Long> showIds = jdbcTemplate.queryForList(
                        "SELECT show_id FROM shows WHERE schedule_id IN (" +
                                String.join(",", registry.getScheduleIds().stream().map(String::valueOf).toList()) + ")",
                        Long.class
                );
                registry.registerShows(showIds);
            }
            if (!registry.getShowIds().isEmpty()) {
                List<Long> bookingIds = jdbcTemplate.queryForList(
                        "SELECT booking_id FROM bookings WHERE show_id IN (" +
                                String.join(",", registry.getShowIds().stream().map(String::valueOf).toList()) + ")",
                        Long.class
                );
                registry.registerBookings(bookingIds);
            }
            registry.cleanUp();
        }
    }

    private Show saveAndRegisterShow(Show show) {
        Show saved = showRepository.save(show);
        if (registry != null) {
            registry.registerShow(saved.getShowId());
            registry.registerShowInventoryCache(saved.getShowId());
        }
        return saved;
    }

    private User createHost() {
        User user = userRepository.save(User.builder()
                .userFullName("Host " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1988, 4, 12))
                .userEmail("host_" + UUID.randomUUID().toString().substring(0, 8) + "@cascade.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.HOST)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        if (registry != null) {
            registry.registerUser(user.getUserId());
        }
        return user;
    }

    private User createAdmin() {
        User user = userRepository.save(User.builder()
                .userFullName("Admin " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1980, 1, 1))
                .userEmail("admin_" + UUID.randomUUID().toString().substring(0, 8) + "@cascade.com")
                .passwordHash(passwordEncoder.encode("AdminPass123!"))
                .userRole(UserRole.ADMIN)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        if (registry != null) {
            registry.registerUser(user.getUserId());
        }
        return user;
    }

    private record HierarchyFixture(Theatre theatre, Auditorium auditorium, Section section, Seat seat) {}

    private HierarchyFixture createHierarchy(Long hostUserId) {
        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Cascade Cinema " + UUID.randomUUID().toString().substring(0, 6))
                .theatreLatitude(12.9716)
                .theatreLongitude(77.5946)
                .theatreStatus(TheatreStatus.ACTIVE)
                .state("Karnataka")
                .city("Bangalore")
                .locality("MG Road")
                .addressLine("1 MG High Street")
                .pincode("560001")
                .ownerUserId(hostUserId)
                .build());

        Auditorium auditorium = auditoriumRepository.save(Auditorium.builder()
                .theatre(theatre)
                .auditoriumName("Audi 1")
                .rows(10)
                .columns(10)
                .auditoriumStatus(AuditoriumStatus.ACTIVE)
                .build());

        Section section = sectionRepository.save(Section.builder()
                .auditorium(auditorium)
                .sectionName("Standard")
                .sectionStatus(SectionStatus.ACTIVE)
                .build());

        Seat seat = seatRepository.save(Seat.builder()
                .section(section)
                .rowName("A")
                .seatPosition(1)
                .gridRow(0)
                .gridCol(0)
                .seatStatus(SeatStatus.ACTIVE)
                .build());

        if (registry != null) {
            registry.registerTheatre(theatre.getTheatreId());
            registry.registerAuditorium(auditorium.getAuditoriumId());
            registry.registerSection(section.getSectionId());
            registry.registerSeat(seat.getSeatId());
        }

        return new HierarchyFixture(theatre, auditorium, section, seat);
    }

    private record MovieFixture(Movie movie, MovieRelease movieRelease, Projection projection) {}

    private MovieFixture createMovieFixture(Schedule schedule) {
        String uid = UUID.randomUUID().toString().substring(0, 8);
        Language language = languageRepository.save(Language.builder()
                .languageName("Lang " + uid)
                .build());

        Certificate certificate = certificateRepository.save(Certificate.builder()
                .certificateSymbol("U " + uid)
                .certificateDescription("Universal")
                .build());

        Movie movie = movieRepository.save(Movie.builder()
                .movieTitle("Movie " + uid)
                .movieDescription("Desc " + uid)
                .build());

        Projection projection = projectionRepository.save(Projection.builder()
                .projectionName("Proj " + uid)
                .build());

        movieProjectionRepository.save(MovieProjection.builder()
                .id(new MovieProjectionId(movie.getMovieId(), projection.getProjectionId()))
                .movie(movie)
                .projection(projection)
                .build());

        MovieRelease movieRelease = movieReleaseRepository.save(MovieRelease.builder()
                .id(new MovieReleaseId(movie.getMovieId(), 1L))
                .movie(movie)
                .language(language)
                .certificate(certificate)
                .movieDuration(120)
                .releaseDate(LocalDate.now(clock).minusDays(10))
                .build());

        scheduleMovieReleaseRepository.save(ScheduleMovieRelease.builder()
                .id(new ScheduleMovieReleaseId(schedule.getScheduleId(), movie.getMovieId(), movieRelease.getId().getMovieReleaseId()))
                .schedule(schedule)
                .build());

        if (registry != null) {
            registry.registerScheduleMovieRelease(schedule.getScheduleId(), movie.getMovieId(), movieRelease.getId().getMovieReleaseId());
            registry.registerMovieRelease(movie.getMovieId(), movieRelease.getId().getMovieReleaseId());
            registry.registerMovieProjection(movie.getMovieId(), projection.getProjectionId());
            registry.registerMovie(movie.getMovieId());
            registry.registerProjection(projection.getProjectionId());
            registry.registerCertificate(certificate.getCertificateId());
            registry.registerLanguage(language.getLanguageId());
        }

        return new MovieFixture(movie, movieRelease, projection);
    }

    @Test
    @DisplayName("1. Host self-disable cascades INACTIVE to all owned resources even with SCHEDULED show")
    void hostSelfDisableCascadesDeactivationToAllResourcesEvenWithScheduledShows() {
        User host = createHost();
        HierarchyFixture fixture = createHierarchy(host.getUserId());

        Schedule sched = scheduleRepository.save(Schedule.builder()
                .theatreId(fixture.theatre().getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(7))
                .bookingStartDate(LocalDate.now(clock))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());

        Schedule expiredSched = scheduleRepository.save(Schedule.builder()
                .theatreId(fixture.theatre().getTheatreId())
                .fromDate(LocalDate.now(clock).minusDays(14))
                .toDate(LocalDate.now(clock).minusDays(8))
                .bookingStartDate(LocalDate.now(clock).minusDays(16))
                .scheduleStatus(ScheduleStatus.EXPIRED)
                .build());

        if (registry != null) {
            registry.registerSchedule(sched.getScheduleId());
            registry.registerSchedule(expiredSched.getScheduleId());
        }

        MovieFixture mf = createMovieFixture(sched);

        Show show = saveAndRegisterShow(Show.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(mf.movie().getMovieId())
                .movieReleaseId(mf.movieRelease().getId().getMovieReleaseId())
                .auditoriumId(fixture.auditorium().getAuditoriumId())
                .projectionId(mf.projection().getProjectionId())
                .showDate(LocalDate.now(clock).plusDays(2))
                .showStartTime(LocalTime.of(18, 0))
                .showStatus(ShowStatus.SCHEDULED)
                .build());

        // Host self-disables account
        userService.selfDisableAccount(host.getUserId());

        // Verify host account is DISABLED
        User updatedHost = userRepository.findById(host.getUserId()).orElseThrow();
        assertThat(updatedHost.getUserAccountStatus()).isEqualTo(UserAccountStatus.DISABLED);

        // Verify all physical resources cascaded to INACTIVE
        Theatre updatedTheatre = theatreRepository.findById(fixture.theatre().getTheatreId()).orElseThrow();
        assertThat(updatedTheatre.getTheatreStatus()).isEqualTo(TheatreStatus.INACTIVE);

        Auditorium updatedAudi = auditoriumRepository.findById(fixture.auditorium().getAuditoriumId()).orElseThrow();
        assertThat(updatedAudi.getAuditoriumStatus()).isEqualTo(AuditoriumStatus.INACTIVE);

        Section updatedSec = sectionRepository.findById(fixture.section().getSectionId()).orElseThrow();
        assertThat(updatedSec.getSectionStatus()).isEqualTo(SectionStatus.INACTIVE);

        Seat updatedSeat = seatRepository.findById(fixture.seat().getSeatId()).orElseThrow();
        assertThat(updatedSeat.getSeatStatus()).isEqualTo(SeatStatus.INACTIVE);

        // Verify schedule cascaded to INACTIVE while EXPIRED schedule remained EXPIRED
        Schedule updatedSchedule = scheduleRepository.findById(sched.getScheduleId()).orElseThrow();
        assertThat(updatedSchedule.getScheduleStatus()).isEqualTo(ScheduleStatus.INACTIVE);

        Schedule updatedExpired = scheduleRepository.findById(expiredSched.getScheduleId()).orElseThrow();
        assertThat(updatedExpired.getScheduleStatus()).isEqualTo(ScheduleStatus.EXPIRED);

        // Historical business record (show) preserved
        Show unchangedShow = showRepository.findById(show.getShowId()).orElseThrow();
        assertThat(unchangedShow.getShowStatus()).isEqualTo(ShowStatus.SCHEDULED);
    }

    @Test
    @DisplayName("2. Admin suspend host cascades INACTIVE to all owned resources and schedules")
    void adminSuspendHostCascadesDeactivationToAllResources() {
        User host = createHost();
        User admin = createAdmin();
        HierarchyFixture fixture = createHierarchy(host.getUserId());

        Schedule sched = scheduleRepository.save(Schedule.builder()
                .theatreId(fixture.theatre().getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(7))
                .bookingStartDate(LocalDate.now(clock))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        if (registry != null) {
            registry.registerSchedule(sched.getScheduleId());
        }

        userService.adminSuspendUser(host.getUserId(), admin.getUserId());

        User updatedHost = userRepository.findById(host.getUserId()).orElseThrow();
        assertThat(updatedHost.getUserAccountStatus()).isEqualTo(UserAccountStatus.SUSPENDED);

        assertThat(theatreRepository.findById(fixture.theatre().getTheatreId()).orElseThrow().getTheatreStatus())
                .isEqualTo(TheatreStatus.INACTIVE);
        assertThat(auditoriumRepository.findById(fixture.auditorium().getAuditoriumId()).orElseThrow().getAuditoriumStatus())
                .isEqualTo(AuditoriumStatus.INACTIVE);
        assertThat(sectionRepository.findById(fixture.section().getSectionId()).orElseThrow().getSectionStatus())
                .isEqualTo(SectionStatus.INACTIVE);
        assertThat(seatRepository.findById(fixture.seat().getSeatId()).orElseThrow().getSeatStatus())
                .isEqualTo(SeatStatus.INACTIVE);

        Schedule updatedSched = scheduleRepository.findById(sched.getScheduleId()).orElseThrow();
        assertThat(updatedSched.getScheduleStatus()).isEqualTo(ScheduleStatus.INACTIVE);
    }

    @Test
    @DisplayName("3. Admin delete host cascades INACTIVE to all owned resources and schedules")
    void adminDeleteHostCascadesDeactivationToAllResources() {
        User host = createHost();
        User admin = createAdmin();
        HierarchyFixture fixture = createHierarchy(host.getUserId());

        Schedule sched = scheduleRepository.save(Schedule.builder()
                .theatreId(fixture.theatre().getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(7))
                .bookingStartDate(LocalDate.now(clock))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        if (registry != null) {
            registry.registerSchedule(sched.getScheduleId());
        }

        userService.adminDeleteUser(host.getUserId(), admin.getUserId());

        User updatedHost = userRepository.findById(host.getUserId()).orElseThrow();
        assertThat(updatedHost.getUserAccountStatus()).isEqualTo(UserAccountStatus.DISABLED);

        assertThat(theatreRepository.findById(fixture.theatre().getTheatreId()).orElseThrow().getTheatreStatus())
                .isEqualTo(TheatreStatus.INACTIVE);
        assertThat(auditoriumRepository.findById(fixture.auditorium().getAuditoriumId()).orElseThrow().getAuditoriumStatus())
                .isEqualTo(AuditoriumStatus.INACTIVE);
        assertThat(sectionRepository.findById(fixture.section().getSectionId()).orElseThrow().getSectionStatus())
                .isEqualTo(SectionStatus.INACTIVE);
        assertThat(seatRepository.findById(fixture.seat().getSeatId()).orElseThrow().getSeatStatus())
                .isEqualTo(SeatStatus.INACTIVE);

        Schedule updatedSched = scheduleRepository.findById(sched.getScheduleId()).orElseThrow();
        assertThat(updatedSched.getScheduleStatus()).isEqualTo(ScheduleStatus.INACTIVE);
    }

    @Test
    @DisplayName("4. Simulated cascade failure rolls back user deactivation and schedule status")
    void simulatedCascadeFailureRollsBackUserDeactivation() {
        User host = createHost();
        HierarchyFixture fixture = createHierarchy(host.getUserId());

        Schedule sched = scheduleRepository.save(Schedule.builder()
                .theatreId(fixture.theatre().getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(7))
                .bookingStartDate(LocalDate.now(clock))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        if (registry != null) {
            registry.registerSchedule(sched.getScheduleId());
        }

        FailureSimulationEventListener.simulateFailure = true;
        try {
            assertThatThrownBy(() -> userService.selfDisableAccount(host.getUserId()))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessageContaining("Simulated cascade failure for test");

            // User must remain ACTIVE due to transaction rollback
            User unchangedHost = userRepository.findById(host.getUserId()).orElseThrow();
            assertThat(unchangedHost.getUserAccountStatus()).isEqualTo(UserAccountStatus.ACTIVE);
            assertThat(unchangedHost.getAuthVersion()).isEqualTo(0);

            // Theatre hierarchy must remain ACTIVE
            Theatre unchangedTheatre = theatreRepository.findById(fixture.theatre().getTheatreId()).orElseThrow();
            assertThat(unchangedTheatre.getTheatreStatus()).isEqualTo(TheatreStatus.ACTIVE);

            // Schedule must remain ACTIVE
            Schedule unchangedSchedule = scheduleRepository.findById(sched.getScheduleId()).orElseThrow();
            assertThat(unchangedSchedule.getScheduleStatus()).isEqualTo(ScheduleStatus.ACTIVE);
        } finally {
            FailureSimulationEventListener.simulateFailure = false;
        }
    }

    @Test
    @DisplayName("5. Repeated deactivation calls are idempotent")
    void repeatedDeactivationEventsAreIdempotent() {
        User host = createHost();
        HierarchyFixture fixture = createHierarchy(host.getUserId());

        Schedule sched = scheduleRepository.save(Schedule.builder()
                .theatreId(fixture.theatre().getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(7))
                .bookingStartDate(LocalDate.now(clock))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        if (registry != null) {
            registry.registerSchedule(sched.getScheduleId());
        }

        transactionTemplate.execute(status -> {
            theatreService.deactivateAllTheatresForHost(host.getUserId());
            // Call second time
            theatreService.deactivateAllTheatresForHost(host.getUserId());
            return null;
        });

        assertThat(theatreRepository.findById(fixture.theatre().getTheatreId()).orElseThrow().getTheatreStatus())
                .isEqualTo(TheatreStatus.INACTIVE);
        assertThat(auditoriumRepository.findById(fixture.auditorium().getAuditoriumId()).orElseThrow().getAuditoriumStatus())
                .isEqualTo(AuditoriumStatus.INACTIVE);
        assertThat(sectionRepository.findById(fixture.section().getSectionId()).orElseThrow().getSectionStatus())
                .isEqualTo(SectionStatus.INACTIVE);
        assertThat(seatRepository.findById(fixture.seat().getSeatId()).orElseThrow().getSeatStatus())
                .isEqualTo(SeatStatus.INACTIVE);

        Schedule updatedSched = scheduleRepository.findById(sched.getScheduleId()).orElseThrow();
        assertThat(updatedSched.getScheduleStatus()).isEqualTo(ScheduleStatus.INACTIVE);
    }

    @Test
    @DisplayName("6. Host reactivation does NOT reactivate theatres or schedules")
    void hostReactivationDoesNotReactivateTheatres() {
        User host = createHost();
        User admin = createAdmin();
        HierarchyFixture fixture = createHierarchy(host.getUserId());

        Schedule sched = scheduleRepository.save(Schedule.builder()
                .theatreId(fixture.theatre().getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(7))
                .bookingStartDate(LocalDate.now(clock))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        if (registry != null) {
            registry.registerSchedule(sched.getScheduleId());
        }

        userService.selfDisableAccount(host.getUserId());

        User disabledHost = userRepository.findById(host.getUserId()).orElseThrow();
        assertThat(disabledHost.getUserAccountStatus()).isEqualTo(UserAccountStatus.DISABLED);

        Theatre deactivatedTheatre = theatreRepository.findById(fixture.theatre().getTheatreId()).orElseThrow();
        assertThat(deactivatedTheatre.getTheatreStatus()).isEqualTo(TheatreStatus.INACTIVE);

        Schedule deactivatedSchedule = scheduleRepository.findById(sched.getScheduleId()).orElseThrow();
        assertThat(deactivatedSchedule.getScheduleStatus()).isEqualTo(ScheduleStatus.INACTIVE);

        // Admin reactivates host
        userService.adminReactivateUser(host.getUserId(), admin.getUserId());

        User reactivatedHost = userRepository.findById(host.getUserId()).orElseThrow();
        assertThat(reactivatedHost.getUserAccountStatus()).isEqualTo(UserAccountStatus.ACTIVE);

        // Theatres and children MUST REMAIN INACTIVE
        assertThat(theatreRepository.findById(fixture.theatre().getTheatreId()).orElseThrow().getTheatreStatus())
                .isEqualTo(TheatreStatus.INACTIVE);
        assertThat(auditoriumRepository.findById(fixture.auditorium().getAuditoriumId()).orElseThrow().getAuditoriumStatus())
                .isEqualTo(AuditoriumStatus.INACTIVE);
        assertThat(sectionRepository.findById(fixture.section().getSectionId()).orElseThrow().getSectionStatus())
                .isEqualTo(SectionStatus.INACTIVE);
        assertThat(seatRepository.findById(fixture.seat().getSeatId()).orElseThrow().getSeatStatus())
                .isEqualTo(SeatStatus.INACTIVE);

        // Schedules MUST ALSO REMAIN INACTIVE
        assertThat(scheduleRepository.findById(sched.getScheduleId()).orElseThrow().getScheduleStatus())
                .isEqualTo(ScheduleStatus.INACTIVE);
    }

    @Test
    @DisplayName("7. Host deactivation leaves other hosts' schedules untouched")
    void hostDeactivationLeavesOtherHostsSchedulesUntouched() {
        User hostA = createHost();
        User hostB = createHost();
        HierarchyFixture fixtureA = createHierarchy(hostA.getUserId());
        HierarchyFixture fixtureB = createHierarchy(hostB.getUserId());

        Schedule schedA = scheduleRepository.save(Schedule.builder()
                .theatreId(fixtureA.theatre().getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(7))
                .bookingStartDate(LocalDate.now(clock))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());

        Schedule schedB = scheduleRepository.save(Schedule.builder()
                .theatreId(fixtureB.theatre().getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(7))
                .bookingStartDate(LocalDate.now(clock))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());

        if (registry != null) {
            registry.registerSchedule(schedA.getScheduleId());
            registry.registerSchedule(schedB.getScheduleId());
        }

        userService.selfDisableAccount(hostA.getUserId());

        // Host A schedule is INACTIVE
        assertThat(scheduleRepository.findById(schedA.getScheduleId()).orElseThrow().getScheduleStatus())
                .isEqualTo(ScheduleStatus.INACTIVE);

        // Host B schedule remains ACTIVE
        assertThat(scheduleRepository.findById(schedB.getScheduleId()).orElseThrow().getScheduleStatus())
                .isEqualTo(ScheduleStatus.ACTIVE);
    }
}

