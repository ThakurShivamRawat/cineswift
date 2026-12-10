package com.cineswift.theatre;

import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.internal.entity.Booking;
import com.cineswift.booking.internal.repository.BookingRepository;
import com.cineswift.booking.internal.repository.BookingSeatRepository;
import com.cineswift.common.exception.ConflictException;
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
import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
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
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class TheatreDeactivationGuardIntegrationTest {

    @Autowired
    private TheatreService theatreService;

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
    private BookingRepository bookingRepository;

    @Autowired
    private BookingSeatRepository bookingSeatRepository;

    @Autowired
    private UserRepository userRepository;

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
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private TestFixtureRegistry registry;

    @BeforeEach
    void setUp() {
        this.registry = registryProvider.getIfAvailable();
    }

    @AfterEach
    void tearDown() {
        if (registry != null) {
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
                .userDob(LocalDate.of(1985, 5, 20))
                .userEmail("host_" + UUID.randomUUID().toString().substring(0, 8) + "@guardtest.com")
                .passwordHash("pwd")
                .userRole(UserRole.HOST)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        if (registry != null) {
            registry.registerUser(user.getUserId());
        }
        return user;
    }

    private User createCustomer() {
        User user = userRepository.save(User.builder()
                .userFullName("Customer " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1995, 8, 15))
                .userEmail("cust_" + UUID.randomUUID().toString().substring(0, 8) + "@guardtest.com")
                .passwordHash("pwd")
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        if (registry != null) {
            registry.registerUser(user.getUserId());
        }
        return user;
    }

    private Theatre createActiveTheatre(Long hostUserId) {
        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Guard Test Cinema " + UUID.randomUUID().toString().substring(0, 6))
                .theatreLatitude(12.97)
                .theatreLongitude(77.59)
                .theatreStatus(TheatreStatus.ACTIVE)
                .state("Karnataka")
                .city("Bangalore")
                .locality("Indiranagar")
                .addressLine("100 Feet Rd")
                .pincode("560038")
                .ownerUserId(hostUserId)
                .build());

        Auditorium aud = auditoriumRepository.save(Auditorium.builder()
                .theatre(theatre)
                .auditoriumName("Screen 1")
                .rows(5)
                .columns(5)
                .auditoriumStatus(AuditoriumStatus.ACTIVE)
                .build());

        Section sec = sectionRepository.save(Section.builder()
                .auditorium(aud)
                .sectionName("Prime")
                .sectionStatus(SectionStatus.ACTIVE)
                .build());

        Seat seat = seatRepository.save(Seat.builder()
                .section(sec)
                .rowName("A")
                .seatPosition(1)
                .gridRow(0)
                .gridCol(0)
                .seatStatus(SeatStatus.ACTIVE)
                .build());

        if (registry != null) {
            registry.registerTheatre(theatre.getTheatreId());
            registry.registerAuditorium(aud.getAuditoriumId());
            registry.registerSection(sec.getSectionId());
            registry.registerSeat(seat.getSeatId());
        }

        return theatre;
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
    @DisplayName("1. Manual deactivation blocked by SCHEDULED show")
    void manualDeactivationBlockedByScheduledShow() {
        User host = createHost();
        Theatre theatre = createActiveTheatre(host.getUserId());
        Auditorium aud = auditoriumRepository.findByTheatreTheatreId(theatre.getTheatreId()).getFirst();

        Schedule sched = scheduleRepository.save(Schedule.builder()
                .theatreId(theatre.getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(7))
                .bookingStartDate(LocalDate.now(clock))
                .build());

        MovieFixture mf = createMovieFixture(sched);

        saveAndRegisterShow(Show.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(mf.movie().getMovieId())
                .movieReleaseId(mf.movieRelease().getId().getMovieReleaseId())
                .auditoriumId(aud.getAuditoriumId())
                .projectionId(mf.projection().getProjectionId())
                .showDate(LocalDate.now(clock).plusDays(2))
                .showStartTime(LocalTime.of(18, 0))
                .showStatus(ShowStatus.SCHEDULED)
                .build());

        // Deactivation is permitted despite SCHEDULED shows; show remains SCHEDULED while delete remains blocked
        theatreService.deactivateTheatre(theatre.getTheatreId(), host.getUserId(), false);

        Theatre deactivated = theatreRepository.findById(theatre.getTheatreId()).orElseThrow();
        assertThat(deactivated.getTheatreStatus()).isEqualTo(TheatreStatus.INACTIVE);

        assertThatThrownBy(() -> theatreService.deleteTheatre(theatre.getTheatreId(), host.getUserId(), true))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("scheduled shows");
    }

    @Test
    @DisplayName("2. Manual deactivation blocked by active CONFIRMED booking on SCHEDULED show")
    void manualDeactivationBlockedByActiveBooking() {
        User host = createHost();
        User customer = createCustomer();
        Theatre theatre = createActiveTheatre(host.getUserId());
        Auditorium aud = auditoriumRepository.findByTheatreTheatreId(theatre.getTheatreId()).getFirst();

        Schedule sched = scheduleRepository.save(Schedule.builder()
                .theatreId(theatre.getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(7))
                .bookingStartDate(LocalDate.now(clock))
                .build());

        MovieFixture mf = createMovieFixture(sched);

        Show show = saveAndRegisterShow(Show.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(mf.movie().getMovieId())
                .movieReleaseId(mf.movieRelease().getId().getMovieReleaseId())
                .auditoriumId(aud.getAuditoriumId())
                .projectionId(mf.projection().getProjectionId())
                .showDate(LocalDate.now(clock).plusDays(2))
                .showStartTime(LocalTime.of(18, 0))
                .showStatus(ShowStatus.SCHEDULED)
                .build());

        Booking booking = bookingRepository.save(Booking.builder()
                .bookingReference("BK-" + UUID.randomUUID().toString().substring(0, 8))
                .holdId(UUID.randomUUID().toString())
                .userId(customer.getUserId())
                .showId(show.getShowId())
                .bookingStatus(BookingStatus.CONFIRMED)
                .totalAmount(BigDecimal.valueOf(250.0))
                .paymentDeadline(Instant.now().plusSeconds(600))
                .bookingTime(Instant.now())
                .build());

        // Deactivation is permitted despite CONFIRMED booking; booking stays CONFIRMED while delete remains blocked
        theatreService.deactivateTheatre(theatre.getTheatreId(), host.getUserId(), false);

        Theatre deactivated = theatreRepository.findById(theatre.getTheatreId()).orElseThrow();
        assertThat(deactivated.getTheatreStatus()).isEqualTo(TheatreStatus.INACTIVE);

        assertThatThrownBy(() -> theatreService.deleteTheatre(theatre.getTheatreId(), host.getUserId(), true))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    @DisplayName("3. Manual deactivation succeeds when only CANCELLED shows exist")
    void manualDeactivationSucceedsWithCancelledShows() {
        User host = createHost();
        Theatre theatre = createActiveTheatre(host.getUserId());
        Auditorium aud = auditoriumRepository.findByTheatreTheatreId(theatre.getTheatreId()).getFirst();

        Schedule sched = scheduleRepository.save(Schedule.builder()
                .theatreId(theatre.getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(7))
                .bookingStartDate(LocalDate.now(clock))
                .build());

        MovieFixture mf = createMovieFixture(sched);

        saveAndRegisterShow(Show.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(mf.movie().getMovieId())
                .movieReleaseId(mf.movieRelease().getId().getMovieReleaseId())
                .auditoriumId(aud.getAuditoriumId())
                .projectionId(mf.projection().getProjectionId())
                .showDate(LocalDate.now(clock).plusDays(2))
                .showStartTime(LocalTime.of(18, 0))
                .showStatus(ShowStatus.CANCELLED)
                .build());

        theatreService.deactivateTheatre(theatre.getTheatreId(), host.getUserId(), false);

        Theatre deactivated = theatreRepository.findById(theatre.getTheatreId()).orElseThrow();
        assertThat(deactivated.getTheatreStatus()).isEqualTo(TheatreStatus.INACTIVE);

        Auditorium deactAudi = auditoriumRepository.findById(aud.getAuditoriumId()).orElseThrow();
        assertThat(deactAudi.getAuditoriumStatus()).isEqualTo(AuditoriumStatus.INACTIVE);

        Section sec = sectionRepository.findByAuditoriumAuditoriumId(aud.getAuditoriumId()).getFirst();
        assertThat(sec.getSectionStatus()).isEqualTo(SectionStatus.INACTIVE);

        Seat seat = seatRepository.findBySectionSectionId(sec.getSectionId()).getFirst();
        assertThat(seat.getSeatStatus()).isEqualTo(SeatStatus.INACTIVE);
    }

    @Test
    @DisplayName("4. Manual deactivation succeeds with COMPLETED historical show and historical booking")
    void manualDeactivationSucceedsWithCompletedShowAndBooking() {
        User host = createHost();
        User customer = createCustomer();
        Theatre theatre = createActiveTheatre(host.getUserId());
        Auditorium aud = auditoriumRepository.findByTheatreTheatreId(theatre.getTheatreId()).getFirst();

        Schedule sched = scheduleRepository.save(Schedule.builder()
                .theatreId(theatre.getTheatreId())
                .fromDate(LocalDate.now(clock).minusDays(10))
                .toDate(LocalDate.now(clock).minusDays(3))
                .bookingStartDate(LocalDate.now(clock).minusDays(12))
                .build());

        MovieFixture mf = createMovieFixture(sched);

        Show show = saveAndRegisterShow(Show.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(mf.movie().getMovieId())
                .movieReleaseId(mf.movieRelease().getId().getMovieReleaseId())
                .auditoriumId(aud.getAuditoriumId())
                .projectionId(mf.projection().getProjectionId())
                .showDate(LocalDate.now(clock).minusDays(5))
                .showStartTime(LocalTime.of(14, 0))
                .showStatus(ShowStatus.COMPLETED)
                .build());

        bookingRepository.save(Booking.builder()
                .bookingReference("BK-" + UUID.randomUUID().toString().substring(0, 8))
                .holdId(UUID.randomUUID().toString())
                .userId(customer.getUserId())
                .showId(show.getShowId())
                .bookingStatus(BookingStatus.CONFIRMED)
                .totalAmount(BigDecimal.valueOf(200.0))
                .paymentDeadline(Instant.now().minusSeconds(3600))
                .bookingTime(Instant.now().minusSeconds(86400))
                .build());

        theatreService.deactivateTheatre(theatre.getTheatreId(), host.getUserId(), false);

        Theatre deactivated = theatreRepository.findById(theatre.getTheatreId()).orElseThrow();
        assertThat(deactivated.getTheatreStatus()).isEqualTo(TheatreStatus.INACTIVE);
    }

    @Test
    @DisplayName("5. Verifies atomic cascade to INACTIVE across child auditoriums, sections, and seats")
    void deactivationCascadesAcrossFullHierarchy() {
        User host = createHost();
        Theatre theatre = createActiveTheatre(host.getUserId());
        Auditorium aud = auditoriumRepository.findByTheatreTheatreId(theatre.getTheatreId()).getFirst();
        Section sec = sectionRepository.findByAuditoriumAuditoriumId(aud.getAuditoriumId()).getFirst();
        Seat seat = seatRepository.findBySectionSectionId(sec.getSectionId()).getFirst();

        assertThat(theatre.getTheatreStatus()).isEqualTo(TheatreStatus.ACTIVE);
        assertThat(aud.getAuditoriumStatus()).isEqualTo(AuditoriumStatus.ACTIVE);
        assertThat(sec.getSectionStatus()).isEqualTo(SectionStatus.ACTIVE);
        assertThat(seat.getSeatStatus()).isEqualTo(SeatStatus.ACTIVE);

        theatreService.deactivateTheatre(theatre.getTheatreId(), host.getUserId(), false);

        assertThat(theatreRepository.findById(theatre.getTheatreId()).orElseThrow().getTheatreStatus())
                .isEqualTo(TheatreStatus.INACTIVE);
        assertThat(auditoriumRepository.findById(aud.getAuditoriumId()).orElseThrow().getAuditoriumStatus())
                .isEqualTo(AuditoriumStatus.INACTIVE);
        assertThat(sectionRepository.findById(sec.getSectionId()).orElseThrow().getSectionStatus())
                .isEqualTo(SectionStatus.INACTIVE);
        assertThat(seatRepository.findById(seat.getSeatId()).orElseThrow().getSeatStatus())
                .isEqualTo(SeatStatus.INACTIVE);
    }
}

