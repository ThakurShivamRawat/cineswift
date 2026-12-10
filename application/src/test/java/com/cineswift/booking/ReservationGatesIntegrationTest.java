package com.cineswift.booking;

import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.dto.booking.CreateBookingRequest;
import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.internal.model.HoldSession;
import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.api.model.ShowInventoryStatus;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.booking.internal.entity.ShowInventory;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
import com.cineswift.booking.internal.repository.ShowInventoryRepository;
import com.cineswift.booking.internal.repository.ShowSectionPriceRepository;
import com.cineswift.booking.internal.service.ShowInventoryProvisionerImpl;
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
import com.cineswift.schedule.api.model.ScheduleStatus;
import com.cineswift.schedule.internal.model.Schedule;
import com.cineswift.schedule.internal.model.ScheduleMovieRelease;
import com.cineswift.schedule.internal.model.ScheduleMovieReleaseId;
import com.cineswift.schedule.internal.repository.ScheduleMovieReleaseRepository;
import com.cineswift.schedule.internal.repository.ScheduleRepository;
import com.cineswift.show.api.model.ShowStatus;
import com.cineswift.show.internal.model.Show;
import com.cineswift.show.internal.repository.ShowRepository;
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
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class ReservationGatesIntegrationTest {

    @Autowired
    private HoldService holdService;

    @Autowired
    private BookingService bookingService;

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
    private ShowRepository showRepository;

    @Autowired
    private ShowInventoryRepository showInventoryRepository;

    @Autowired
    private ShowSectionPriceRepository showSectionPriceRepository;

    @Autowired
    private ShowInventoryProvisionerImpl showInventoryProvisioner;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private Clock clock;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;
    private User customer;
    private Long theatreId;
    private Long auditoriumId;
    private Long sectionId;
    private Long seatId;
    private Long movieId;
    private Long releaseId;
    private Long projectionId;

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();
        String uid = UUID.randomUUID().toString().substring(0, 8);

        User host = userRepository.save(User.builder()
                .userFullName("Gate Host " + uid)
                .userEmail("gate_h_" + uid + "@test.com")
                .userDob(LocalDate.of(1990, 1, 1))
                .passwordHash("hash")
                .userRole(UserRole.HOST)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(host.getUserId());

        customer = userRepository.save(User.builder()
                .userFullName("Gate Cust " + uid)
                .userEmail("gate_c_" + uid + "@test.com")
                .userDob(LocalDate.of(1995, 5, 20))
                .passwordHash("hash")
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(customer.getUserId());

        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Gate Theatre " + uid)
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
        theatreId = theatre.getTheatreId();

        Auditorium auditorium = auditoriumRepository.save(Auditorium.builder()
                .theatre(theatre)
                .auditoriumName("Audi " + uid)
                .rows(10)
                .columns(10)
                .build());
        registry.registerAuditorium(auditorium.getAuditoriumId());
        auditoriumId = auditorium.getAuditoriumId();

        sectionId = jdbcTemplate.queryForObject(
                "INSERT INTO sections (auditorium_id, section_name, created_at, updated_at) VALUES (?, 'Balcony', NOW(), NOW()) RETURNING section_id",
                Long.class, auditoriumId);
        registry.registerSection(sectionId);

        seatId = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) VALUES (?, 'A', 1, 1, 1, NOW(), NOW()) RETURNING seat_id",
                Long.class, sectionId);

        Language language = languageRepository.save(Language.builder().languageName("Lang " + uid).build());
        registry.registerLanguage(language.getLanguageId());

        Certificate certificate = certificateRepository.save(Certificate.builder().certificateSymbol("U " + uid).certificateDescription("Universal").build());
        registry.registerCertificate(certificate.getCertificateId());

        Movie movie = movieRepository.save(Movie.builder().movieTitle("Movie " + uid).movieDescription("Desc").build());
        registry.registerMovie(movie.getMovieId());
        movieId = movie.getMovieId();

        Projection projection = projectionRepository.save(Projection.builder().projectionName("Proj " + uid).build());
        registry.registerProjection(projection.getProjectionId());
        projectionId = projection.getProjectionId();

        movieProjectionRepository.save(MovieProjection.builder()
                .id(new MovieProjectionId(movieId, projectionId))
                .movie(movie)
                .projection(projection)
                .build());
        registry.registerMovieProjection(movieId, projectionId);

        releaseId = 1L;
        movieReleaseRepository.save(MovieRelease.builder()
                .id(new MovieReleaseId(movieId, releaseId))
                .movie(movie)
                .language(language)
                .certificate(certificate)
                .movieDuration(120)
                .releaseDate(LocalDate.of(2026, 9, 1))
                .build());
        registry.registerMovieRelease(movieId, releaseId);
    }

    @AfterEach
    void tearDown() {
        if (registry != null) {
            registry.cleanUp();
        }
    }

    private Long createShowWithSchedule(ScheduleStatus status, LocalDate bookingStartDate, LocalDate showDate, LocalTime showStartTime) {
        LocalDate friday = showDate;
        LocalDate thursday = friday.plusDays(6);

        Schedule schedule = scheduleRepository.save(Schedule.builder()
                .theatreId(theatreId)
                .fromDate(friday)
                .toDate(thursday)
                .bookingStartDate(bookingStartDate)
                .scheduleStatus(status)
                .build());
        registry.registerSchedule(schedule.getScheduleId());

        scheduleMovieReleaseRepository.save(ScheduleMovieRelease.builder()
                .id(new ScheduleMovieReleaseId(schedule.getScheduleId(), movieId, releaseId))
                .schedule(schedule)
                .build());
        registry.registerScheduleMovieRelease(schedule.getScheduleId(), movieId, releaseId);

        Show show = showRepository.save(Show.builder()
                .scheduleId(schedule.getScheduleId())
                .movieId(movieId)
                .movieReleaseId(releaseId)
                .auditoriumId(auditoriumId)
                .projectionId(projectionId)
                .showDate(showDate)
                .showStartTime(showStartTime)
                .showStatus(ShowStatus.SCHEDULED)
                .build());
        registry.registerShow(show.getShowId());
        registry.registerShowInventoryCache(show.getShowId());

        showSectionPriceRepository.save(ShowSectionPrice.builder()
                .showId(show.getShowId())
                .sectionId(sectionId)
                .price(new BigDecimal("300.00"))
                .build());

        showInventoryProvisioner.provisionInventoryForShow(show.getShowId(), auditoriumId);
        return show.getShowId();
    }

    @Test
    @DisplayName("Task 2: Hold acquisition is rejected when schedule is not ACTIVE (DRAFT, INACTIVE, EXPIRED)")
    void testHoldRejectedWhenScheduleNotActive() {
        LocalDate today = LocalDate.now(clock);
        LocalDate showDate = today.plusDays(5);

        // 1. DRAFT schedule
        Long draftShowId = createShowWithSchedule(ScheduleStatus.DRAFT, today.minusDays(1), showDate, LocalTime.of(18, 0));
        assertThatThrownBy(() -> holdService.acquireHold(draftShowId, customer.getUserId(), List.of(seatId)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Cannot acquire hold for schedule")
                .hasMessageContaining("DRAFT");

        // 2. INACTIVE schedule
        Long inactiveShowId = createShowWithSchedule(ScheduleStatus.INACTIVE, today.minusDays(1), showDate.plusWeeks(1), LocalTime.of(18, 0));
        assertThatThrownBy(() -> holdService.acquireHold(inactiveShowId, customer.getUserId(), List.of(seatId)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Cannot acquire hold for schedule")
                .hasMessageContaining("INACTIVE");

        // 3. EXPIRED schedule
        Long expiredShowId = createShowWithSchedule(ScheduleStatus.EXPIRED, today.minusDays(10), showDate.plusWeeks(2), LocalTime.of(18, 0));
        assertThatThrownBy(() -> holdService.acquireHold(expiredShowId, customer.getUserId(), List.of(seatId)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Cannot acquire hold for schedule")
                .hasMessageContaining("EXPIRED");
    }

    @Test
    @DisplayName("Task 2: Hold acquisition is rejected before bookingStartDate opens")
    void testHoldRejectedBeforeBookingOpens() {
        LocalDate today = LocalDate.now(clock);
        LocalDate showDate = today.plusDays(5);
        LocalDate futureBookingStartDate = today.plusDays(2); // opens 2 days in the future

        Long showId = createShowWithSchedule(ScheduleStatus.ACTIVE, futureBookingStartDate, showDate, LocalTime.of(18, 0));

        assertThatThrownBy(() -> holdService.acquireHold(showId, customer.getUserId(), List.of(seatId)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Booking has not opened yet");
    }

    @Test
    @DisplayName("Task 3: Hold acquisition is rejected once show start time arrives or passes")
    void testHoldRejectedAtOrAfterShowStartTime() {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate today = now.toLocalDate();
        LocalTime pastTime = now.toLocalTime().minusMinutes(5);

        Long pastShowId = createShowWithSchedule(ScheduleStatus.ACTIVE, today.minusDays(2), today, pastTime);

        assertThatThrownBy(() -> holdService.acquireHold(pastShowId, customer.getUserId(), List.of(seatId)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Cannot acquire hold because show")
                .hasMessageContaining("has already started");
    }

    @Test
    @DisplayName("Task 2 & 3: Hold acquisition and booking succeed when gates pass (ACTIVE, booking open, before start time)")
    void testHoldAndBookingSucceedWhenGatesPass() {
        LocalDate today = LocalDate.now(clock);
        LocalDate showDate = today.plusDays(5);

        Long validShowId = createShowWithSchedule(ScheduleStatus.ACTIVE, today.minusDays(1), showDate, LocalTime.of(18, 0));

        HoldResponse hold = holdService.acquireHold(validShowId, customer.getUserId(), List.of(seatId));
        assertThat(hold.getHoldId()).isNotNull();

        BookingResponse booking = bookingService.createBooking(validShowId,
                CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customer.getUserId());
        registry.registerBooking(booking.getBookingId());

        assertThat(booking.getBookingId()).isNotNull();
        assertThat(booking.getBookingStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
    }

    @Test
    @DisplayName("Gate: createBooking rejects existing valid hold when schedule becomes INACTIVE")
    void testCreateBookingRejectedWhenScheduleInactive() {
        LocalDate today = LocalDate.now(clock);
        Long validShowId = createShowWithSchedule(ScheduleStatus.ACTIVE, today.minusDays(1), today.plusDays(5), LocalTime.of(18, 0));

        HoldResponse hold = holdService.acquireHold(validShowId, customer.getUserId(), List.of(seatId));
        Show show = showRepository.findById(validShowId).orElseThrow();
        Schedule schedule = scheduleRepository.findById(show.getScheduleId()).orElseThrow();
        schedule.setScheduleStatus(ScheduleStatus.INACTIVE);
        scheduleRepository.saveAndFlush(schedule);

        assertThatThrownBy(() -> bookingService.createBooking(
                validShowId,
                CreateBookingRequest.builder().holdId(hold.getHoldId()).build(),
                customer.getUserId()))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("INACTIVE");
    }

    @Test
    @DisplayName("Gate: createBooking rejects existing valid hold when schedule becomes EXPIRED")
    void testCreateBookingRejectedWhenScheduleExpired() {
        LocalDate today = LocalDate.now(clock);
        Long validShowId = createShowWithSchedule(ScheduleStatus.ACTIVE, today.minusDays(1), today.plusDays(5), LocalTime.of(18, 0));

        HoldResponse hold = holdService.acquireHold(validShowId, customer.getUserId(), List.of(seatId));
        Show show = showRepository.findById(validShowId).orElseThrow();
        Schedule schedule = scheduleRepository.findById(show.getScheduleId()).orElseThrow();
        schedule.setScheduleStatus(ScheduleStatus.EXPIRED);
        scheduleRepository.saveAndFlush(schedule);

        assertThatThrownBy(() -> bookingService.createBooking(
                validShowId,
                CreateBookingRequest.builder().holdId(hold.getHoldId()).build(),
                customer.getUserId()))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("EXPIRED");
    }

    @Test
    @DisplayName("Gate: createBooking rejects existing valid hold when show start time has passed")
    void testCreateBookingRejectedWhenShowStartTimePassed() {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate today = now.toLocalDate();
        Long showId = createShowWithSchedule(ScheduleStatus.ACTIVE, today.minusDays(2), today.plusDays(1), LocalTime.of(18, 0));

        HoldResponse hold = holdService.acquireHold(showId, customer.getUserId(), List.of(seatId));

        // Move show start time into the past relative to fixed clock
        Show show = showRepository.findById(showId).orElseThrow();
        show.setShowDate(today);
        show.setShowStartTime(now.toLocalTime().minusMinutes(5));
        showRepository.saveAndFlush(show);

        assertThatThrownBy(() -> bookingService.createBooking(
                showId,
                CreateBookingRequest.builder().holdId(hold.getHoldId()).build(),
                customer.getUserId()))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("has already started");
    }

    @Test
    @DisplayName("Idempotency: createBooking replay after show start succeeds and booking remains retrievable")
    void testCreateBookingIdempotentReplayAfterShowStart() {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate today = now.toLocalDate();
        Long showId = createShowWithSchedule(ScheduleStatus.ACTIVE, today.minusDays(2), today.plusDays(1), LocalTime.of(18, 0));

        HoldResponse hold = holdService.acquireHold(showId, customer.getUserId(), List.of(seatId));
        BookingResponse created = bookingService.createBooking(
                showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customer.getUserId());
        registry.registerBooking(created.getBookingId());

        // Move show start time into the past
        Show show = showRepository.findById(showId).orElseThrow();
        show.setShowDate(today);
        show.setShowStartTime(now.toLocalTime().minusMinutes(10));
        showRepository.saveAndFlush(show);

        BookingResponse replayed = bookingService.createBooking(
                showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customer.getUserId());
        assertThat(replayed.getBookingId()).isEqualTo(created.getBookingId());
        assertThat(replayed.getBookingReference()).isEqualTo(created.getBookingReference());

        BookingResponse fetched = bookingService.getBooking(created.getBookingId(), customer.getUserId(), false);
        assertThat(fetched.getBookingId()).isEqualTo(created.getBookingId());
        assertThat(bookingService.getUserBookings(customer.getUserId()))
                .extracting(BookingResponse::getBookingId)
                .contains(created.getBookingId());
    }

    @Test
    @DisplayName("Idempotency: createBooking replay after schedule expiration succeeds and booking remains retrievable")
    void testCreateBookingIdempotentReplayAfterScheduleExpiration() {
        LocalDate today = LocalDate.now(clock);
        Long showId = createShowWithSchedule(ScheduleStatus.ACTIVE, today.minusDays(2), today.plusDays(5), LocalTime.of(18, 0));

        HoldResponse hold = holdService.acquireHold(showId, customer.getUserId(), List.of(seatId));
        BookingResponse created = bookingService.createBooking(
                showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customer.getUserId());
        registry.registerBooking(created.getBookingId());

        Show show = showRepository.findById(showId).orElseThrow();
        Schedule schedule = scheduleRepository.findById(show.getScheduleId()).orElseThrow();
        schedule.setScheduleStatus(ScheduleStatus.EXPIRED);
        scheduleRepository.saveAndFlush(schedule);

        BookingResponse replayed = bookingService.createBooking(
                showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customer.getUserId());
        assertThat(replayed.getBookingId()).isEqualTo(created.getBookingId());
        assertThat(replayed.getBookingReference()).isEqualTo(created.getBookingReference());

        BookingResponse fetched = bookingService.getBooking(created.getBookingId(), customer.getUserId(), false);
        assertThat(fetched.getBookingId()).isEqualTo(created.getBookingId());
    }

    @Test
    @DisplayName("Cutoff: Existing hold can still be retrieved and released after show cutoff passes")
    void testExistingHoldRetrievalAndReleaseAfterCutoff() {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate today = now.toLocalDate();
        Long showId = createShowWithSchedule(ScheduleStatus.ACTIVE, today.minusDays(2), today.plusDays(1), LocalTime.of(18, 0));

        HoldResponse hold = holdService.acquireHold(showId, customer.getUserId(), List.of(seatId));

        // Pass show start cutoff
        Show show = showRepository.findById(showId).orElseThrow();
        show.setShowDate(today);
        show.setShowStartTime(now.toLocalTime().minusMinutes(5));
        showRepository.saveAndFlush(show);

        HoldSession retrieved = holdService.getHoldSession(showId, hold.getHoldId(), customer.getUserId());
        assertThat(retrieved.getHoldId()).isEqualTo(hold.getHoldId());
        assertThat(retrieved.getSeatIds()).containsExactly(seatId);

        holdService.releaseHold(showId, hold.getHoldId(), customer.getUserId());

        ShowInventory releasedInv = showInventoryRepository.findByShowIdAndSeatId(showId, seatId).orElseThrow();
        assertThat(releasedInv.getStatus()).isEqualTo(ShowInventoryStatus.AVAILABLE);
        assertThat(releasedInv.getHoldId()).isNull();
    }
}
