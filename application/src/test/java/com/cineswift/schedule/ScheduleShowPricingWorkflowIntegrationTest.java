package com.cineswift.schedule;

import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.dto.booking.CreateBookingRequest;
import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.dto.pricing.ReplaceShowPricingRequest;
import com.cineswift.booking.api.dto.pricing.SectionPriceItemRequest;
import com.cineswift.booking.api.dto.pricing.ShowSectionPriceResponse;
import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.api.model.ShowInventoryStatus;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.booking.internal.entity.BookingSeat;
import com.cineswift.booking.internal.entity.ShowInventory;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
import com.cineswift.booking.internal.repository.BookingRepository;
import com.cineswift.booking.internal.repository.BookingSeatRepository;
import com.cineswift.booking.internal.repository.ShowInventoryRepository;
import com.cineswift.booking.internal.repository.ShowSectionPriceRepository;
import com.cineswift.common.exception.ConflictException;
import com.cineswift.movie.api.model.MovieReleaseStatus;
import com.cineswift.movie.api.model.MovieStatus;
import com.cineswift.movie.api.model.ProjectionStatus;
import com.cineswift.movie.api.service.MovieReleaseService;
import com.cineswift.movie.api.service.MovieService;
import com.cineswift.movie.api.service.ProjectionService;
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
import com.cineswift.notification.api.service.NotificationService;
import com.cineswift.payment.api.dto.InitiatePaymentRequest;
import com.cineswift.payment.api.dto.PaymentResponse;
import com.cineswift.payment.api.dto.SimulatePaymentRequest;
import com.cineswift.payment.api.model.PaymentOutcome;
import com.cineswift.payment.api.model.PaymentStatus;
import com.cineswift.payment.api.model.RefundStatus;
import com.cineswift.payment.api.service.PaymentService;
import com.cineswift.payment.internal.entity.Payment;
import com.cineswift.payment.internal.repository.PaymentRepository;
import com.cineswift.schedule.api.dto.AddMovieReleaseToScheduleRequest;
import com.cineswift.schedule.api.dto.CreateScheduleRequest;
import com.cineswift.schedule.api.dto.DeactivateScheduleRequest;
import com.cineswift.schedule.api.dto.ScheduleResponse;
import com.cineswift.schedule.api.dto.UpdateScheduleRequest;
import com.cineswift.schedule.api.exception.DuplicateScheduleException;
import com.cineswift.schedule.api.model.ScheduleDeactivationMode;
import com.cineswift.schedule.api.model.ScheduleStatus;
import com.cineswift.schedule.api.service.ScheduleService;
import com.cineswift.schedule.internal.model.Schedule;
import com.cineswift.schedule.internal.model.ScheduleMovieRelease;
import com.cineswift.schedule.internal.model.ScheduleMovieReleaseId;
import com.cineswift.schedule.internal.repository.ScheduleMovieReleaseRepository;
import com.cineswift.schedule.internal.repository.ScheduleRepository;
import com.cineswift.show.api.dto.CreateShowRequest;
import com.cineswift.show.api.dto.ShowResponse;
import com.cineswift.show.api.model.ShowStatus;
import com.cineswift.show.api.service.ShowService;
import com.cineswift.show.internal.model.Show;
import com.cineswift.show.internal.repository.ShowRepository;
import com.cineswift.test.util.TestFixtureRegistry;
import com.cineswift.theatre.api.model.AuditoriumStatus;
import com.cineswift.theatre.api.model.SeatStatus;
import com.cineswift.theatre.api.model.SectionStatus;
import com.cineswift.theatre.api.model.TheatreStatus;
import com.cineswift.theatre.api.service.AuditoriumService;
import com.cineswift.theatre.api.service.SeatService;
import com.cineswift.theatre.api.service.TheatreService;
import com.cineswift.theatre.internal.model.Auditorium;
import com.cineswift.theatre.internal.model.Seat;
import com.cineswift.theatre.internal.model.Section;
import com.cineswift.theatre.internal.model.Theatre;
import com.cineswift.theatre.internal.repository.AuditoriumRepository;
import com.cineswift.theatre.internal.repository.SeatRepository;
import com.cineswift.theatre.internal.repository.SectionRepository;
import com.cineswift.theatre.internal.repository.TheatreRepository;
import com.cineswift.ticket.api.dto.TicketResponse;
import com.cineswift.ticket.api.dto.TicketVerifyResponse;
import com.cineswift.ticket.api.model.TicketStatus;
import com.cineswift.ticket.api.service.TicketService;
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
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ScheduleShowPricingWorkflowIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private TheatreRepository theatreRepository;
    @Autowired private AuditoriumRepository auditoriumRepository;
    @Autowired private SectionRepository sectionRepository;
    @Autowired private SeatRepository seatRepository;
    @Autowired private MovieRepository movieRepository;
    @Autowired private LanguageRepository languageRepository;
    @Autowired private CertificateRepository certificateRepository;
    @Autowired private ProjectionRepository projectionRepository;
    @Autowired private MovieProjectionRepository movieProjectionRepository;
    @Autowired private MovieReleaseRepository movieReleaseRepository;
    @Autowired private ScheduleRepository scheduleRepository;
    @Autowired private ScheduleMovieReleaseRepository scheduleMovieReleaseRepository;
    @Autowired private ShowRepository showRepository;
    @Autowired private ShowInventoryRepository showInventoryRepository;
    @Autowired private ShowSectionPriceRepository showSectionPriceRepository;
    @Autowired private BookingRepository bookingRepository;
    @Autowired private BookingSeatRepository bookingSeatRepository;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private ScheduleService scheduleService;
    @Autowired private ShowService showService;
    @Autowired private HoldService holdService;
    @Autowired private BookingService bookingService;
    @Autowired private PaymentService paymentService;
    @Autowired private TicketService ticketService;
    @Autowired private TheatreService theatreService;
    @Autowired private AuditoriumService auditoriumService;
    @Autowired private SeatService seatService;
    @Autowired private MovieService movieService;
    @Autowired private MovieReleaseService movieReleaseService;
    @Autowired private ProjectionService projectionService;
    @Autowired private Clock clock;
    @Autowired private ObjectProvider<TestFixtureRegistry> registryProvider;
    @Autowired private JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    private NotificationService notificationService;

    private TestFixtureRegistry registry;

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();
        Mockito.reset(notificationService);
    }

    @AfterEach
    void tearDown() {
        if (registry == null) {
            return;
        }
        if (!registry.getTheatreIds().isEmpty()) {
            String tIn = String.join(",", registry.getTheatreIds().stream().map(String::valueOf).toList());
            registry.registerAuditoriums(jdbcTemplate.queryForList(
                    "SELECT auditorium_id FROM auditoriums WHERE theatre_id IN (" + tIn + ")", Long.class));
            registry.registerSchedules(jdbcTemplate.queryForList(
                    "SELECT schedule_id FROM schedules WHERE theatre_id IN (" + tIn + ")", Long.class));
        }
        if (!registry.getScheduleIds().isEmpty()) {
            String sIn = String.join(",", registry.getScheduleIds().stream().map(String::valueOf).toList());
            List<Long> showIds = jdbcTemplate.queryForList(
                    "SELECT show_id FROM shows WHERE schedule_id IN (" + sIn + ")", Long.class);
            registry.registerShows(showIds);
        }
        if (!registry.getShowIds().isEmpty()) {
            String shIn = String.join(",", registry.getShowIds().stream().map(String::valueOf).toList());
            registry.registerBookings(jdbcTemplate.queryForList(
                    "SELECT booking_id FROM bookings WHERE show_id IN (" + shIn + ")", Long.class));
        }
        registry.cleanUp();
    }

    private User createUser(UserRole role) {
        User u = userRepository.save(User.builder()
                .userFullName(role.name() + " " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1990, 1, 15))
                .userEmail(role.name().toLowerCase() + "_" + UUID.randomUUID().toString().substring(0, 8) + "@wf.com")
                .passwordHash("pwd")
                .userRole(role)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(u.getUserId());
        return u;
    }

    private RequestPostProcessor auth(User user) {
        return jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_" + user.getUserRole().name()))
                .jwt(j -> j.subject(user.getUserId().toString()).claim("role", user.getUserRole().name()));
    }

    private record Fixture(User host, User customer, User admin, Theatre theatre, Auditorium auditorium,
                           Section sec1, Section sec2, Seat seat1, Seat seat2, Seat seat3,
                           Movie movie, MovieRelease release, Projection projection) {}

    private Fixture createBaseFixture() {
        User host = createUser(UserRole.HOST);
        User customer = createUser(UserRole.CUSTOMER);
        User admin = createUser(UserRole.ADMIN);

        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("WF Cinema " + UUID.randomUUID().toString().substring(0, 6))
                .theatreLatitude(12.95)
                .theatreLongitude(77.60)
                .theatreStatus(TheatreStatus.ACTIVE)
                .state("KA")
                .city("BLR")
                .locality("Indiranagar")
                .addressLine("100 Feet Rd")
                .pincode("560038")
                .ownerUserId(host.getUserId())
                .build());
        registry.registerTheatre(theatre.getTheatreId());

        Auditorium aud = auditoriumRepository.save(Auditorium.builder()
                .theatre(theatre)
                .auditoriumName("Audi 1")
                .rows(10)
                .columns(10)
                .auditoriumStatus(AuditoriumStatus.ACTIVE)
                .build());
        registry.registerAuditorium(aud.getAuditoriumId());

        Section sec1 = sectionRepository.save(Section.builder()
                .auditorium(aud).sectionName("Gold").sectionStatus(SectionStatus.ACTIVE).build());
        Section sec2 = sectionRepository.save(Section.builder()
                .auditorium(aud).sectionName("Silver").sectionStatus(SectionStatus.ACTIVE).build());
        registry.registerSection(sec1.getSectionId());
        registry.registerSection(sec2.getSectionId());

        Seat seat1 = seatRepository.save(Seat.builder()
                .section(sec1).rowName("A").seatPosition(1).gridRow(0).gridCol(0).seatStatus(SeatStatus.ACTIVE).build());
        Seat seat2 = seatRepository.save(Seat.builder()
                .section(sec1).rowName("A").seatPosition(2).gridRow(0).gridCol(1).seatStatus(SeatStatus.ACTIVE).build());
        Seat seat3 = seatRepository.save(Seat.builder()
                .section(sec2).rowName("B").seatPosition(1).gridRow(1).gridCol(0).seatStatus(SeatStatus.ACTIVE).build());
        registry.registerSeat(seat1.getSeatId());
        registry.registerSeat(seat2.getSeatId());
        registry.registerSeat(seat3.getSeatId());

        String uid = UUID.randomUUID().toString().substring(0, 8);
        Language lang = languageRepository.save(Language.builder().languageName("Lang-" + uid).build());
        Certificate cert = certificateRepository.save(Certificate.builder().certificateSymbol("U-" + uid).certificateDescription("U").build());
        Movie movie = movieRepository.save(Movie.builder().movieTitle("Movie-" + uid).movieDescription("Desc").build());
        Projection proj = projectionRepository.save(Projection.builder().projectionName("IMAX-" + uid).build());
        movieProjectionRepository.save(MovieProjection.builder()
                .id(new MovieProjectionId(movie.getMovieId(), proj.getProjectionId()))
                .movie(movie).projection(proj).build());
        MovieRelease rel = movieReleaseRepository.save(MovieRelease.builder()
                .id(new MovieReleaseId(movie.getMovieId(), 1L))
                .movie(movie).language(lang).certificate(cert).movieDuration(120)
                .releaseDate(LocalDate.now(clock).minusDays(5))
                .build());

        registry.registerLanguage(lang.getLanguageId());
        registry.registerCertificate(cert.getCertificateId());
        registry.registerMovie(movie.getMovieId());
        registry.registerProjection(proj.getProjectionId());
        registry.registerMovieProjection(movie.getMovieId(), proj.getProjectionId());
        registry.registerMovieRelease(movie.getMovieId(), rel.getId().getMovieReleaseId());

        return new Fixture(host, customer, admin, theatre, aud, sec1, sec2, seat1, seat2, seat3, movie, rel, proj);
    }

    private Schedule createActiveScheduleAndShowSetup(Fixture f, LocalDate fromDate, LocalDate toDate, LocalDate bookingStartDate) {
        Schedule sched = scheduleRepository.save(Schedule.builder()
                .theatreId(f.theatre().getTheatreId())
                .fromDate(fromDate)
                .toDate(toDate)
                .bookingStartDate(bookingStartDate)
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        registry.registerSchedule(sched.getScheduleId());

        scheduleMovieReleaseRepository.save(ScheduleMovieRelease.builder()
                .id(new ScheduleMovieReleaseId(sched.getScheduleId(), f.movie().getMovieId(), f.release().getId().getMovieReleaseId()))
                .schedule(sched)
                .build());
        registry.registerScheduleMovieRelease(sched.getScheduleId(), f.movie().getMovieId(), f.release().getId().getMovieReleaseId());
        return sched;
    }

    @Test
    @DisplayName("1. Schedule ongoing-week creation, DB overlap exclusion constraint, publish flow, and update guards")
    void scheduleCreationConstraintPublishAndUpdateGuards() {
        Fixture f = createBaseFixture();
        LocalDate today = LocalDate.now(clock);

        LocalDate currentFriday = today.minusDays(1); // 2026-10-09 (Friday)
        LocalDate currentThursday = currentFriday.plusDays(6); // 2026-10-15 (Thursday)

        // Ongoing week succeeds (fromDate < today <= toDate)
        ScheduleResponse ongoing = scheduleService.createSchedule(CreateScheduleRequest.builder()
                .theatreId(f.theatre().getTheatreId())
                .fromDate(currentFriday)
                .toDate(currentThursday)
                .bookingStartDate(currentFriday.minusDays(1))
                .build(), f.host().getUserId(), false);
        registry.registerSchedule(ongoing.getScheduleId());
        assertThat(ongoing.getScheduleStatus()).isEqualTo(ScheduleStatus.DRAFT);

        // Entirely past week (toDate < today) is rejected
        LocalDate pastFriday = currentFriday.minusWeeks(1);
        assertThatThrownBy(() -> scheduleService.createSchedule(CreateScheduleRequest.builder()
                .theatreId(f.theatre().getTheatreId())
                .fromDate(pastFriday)
                .toDate(pastFriday.plusDays(6))
                .bookingStartDate(pastFriday.minusDays(1))
                .build(), f.host().getUserId(), false))
                .isInstanceOf(IllegalArgumentException.class);

        // Overlapping schedule rejected at service layer (DuplicateScheduleException)
        assertThatThrownBy(() -> scheduleService.createSchedule(CreateScheduleRequest.builder()
                .theatreId(f.theatre().getTheatreId())
                .fromDate(currentFriday)
                .toDate(currentThursday)
                .bookingStartDate(currentFriday)
                .build(), f.host().getUserId(), false))
                .isInstanceOf(DuplicateScheduleException.class);

        // PostgreSQL excl_schedules_theatre_daterange directly rejects raw SQL partial-overlapping insert
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO schedules (theatre_id, from_date, to_date, booking_start_date, schedule_status, created_at, updated_at) " +
                        "VALUES (?, ?, ?, ?, 'DRAFT', NOW(), NOW())",
                f.theatre().getTheatreId(), today, today.plusDays(6), today))
                .isInstanceOf(DataIntegrityViolationException.class);

        // Cannot bypass publish lifecycle via updateSchedule
        assertThatThrownBy(() -> scheduleService.updateSchedule(ongoing.getScheduleId(), UpdateScheduleRequest.builder()
                .scheduleStatus(ScheduleStatus.ACTIVE).build(), f.host().getUserId(), false))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    @DisplayName("1b. Publish requires active MovieRelease and updateSchedule freezes dates on customer activity & booking window")
    void schedulePublishAndDateFreezeGuards() {
        Fixture f = createBaseFixture();
        LocalDate today = LocalDate.now(clock);

        Schedule draft = scheduleRepository.save(Schedule.builder()
                .theatreId(f.theatre().getTheatreId())
                .fromDate(today.minusDays(1))
                .toDate(today.plusDays(5))
                .bookingStartDate(today.minusDays(2))
                .scheduleStatus(ScheduleStatus.DRAFT)
                .build());
        registry.registerSchedule(draft.getScheduleId());

        scheduleMovieReleaseRepository.save(ScheduleMovieRelease.builder()
                .id(new ScheduleMovieReleaseId(draft.getScheduleId(), f.movie().getMovieId(), f.release().getId().getMovieReleaseId()))
                .schedule(draft).build());
        registry.registerScheduleMovieRelease(draft.getScheduleId(), f.movie().getMovieId(), f.release().getId().getMovieReleaseId());

        // Deactivate release before publish -> publish blocked
        movieReleaseService.deactivateMovieRelease(f.movie().getMovieId(), f.release().getId().getMovieReleaseId());
        assertThatThrownBy(() -> scheduleService.publishSchedule(draft.getScheduleId(), f.host().getUserId(), false))
                .isInstanceOf(ConflictException.class);

        // Adding inactive release to another schedule is blocked
        Schedule draft2 = scheduleRepository.save(Schedule.builder()
                .theatreId(f.theatre().getTheatreId())
                .fromDate(today.plusDays(10))
                .toDate(today.plusDays(15))
                .bookingStartDate(today.plusDays(8))
                .scheduleStatus(ScheduleStatus.DRAFT)
                .build());
        registry.registerSchedule(draft2.getScheduleId());
        assertThatThrownBy(() -> scheduleService.addMovieReleaseToSchedule(draft2.getScheduleId(),
                AddMovieReleaseToScheduleRequest.builder()
                        .movieId(f.movie().getMovieId())
                        .movieReleaseId(f.release().getId().getMovieReleaseId())
                        .build(), f.host().getUserId(), false))
                .isInstanceOf(ConflictException.class);

        // Reactivate release -> publish succeeds
        movieReleaseService.reactivateMovieRelease(f.movie().getMovieId(), f.release().getId().getMovieReleaseId());
        ScheduleResponse published = scheduleService.publishSchedule(draft.getScheduleId(), f.host().getUserId(), false);
        assertThat(published.getScheduleStatus()).isEqualTo(ScheduleStatus.ACTIVE);

        // Create a scheduled show on active schedule (booking window already open today == today)
        ShowResponse show = showService.createShow(CreateShowRequest.builder()
                .scheduleId(draft.getScheduleId())
                .movieId(f.movie().getMovieId())
                .movieReleaseId(f.release().getId().getMovieReleaseId())
                .auditoriumId(f.auditorium().getAuditoriumId())
                .projectionId(f.projection().getProjectionId())
                .showDate(today.plusDays(3))
                .showStartTime(LocalTime.of(18, 0))
                .build(), f.host().getUserId(), false);
        registry.registerShow(show.getShowId());
        registry.registerShowInventoryCache(show.getShowId());
        registry.registerShowInventoryCache(show.getShowId());
        showSectionPriceRepository.save(ShowSectionPrice.builder()
                .showId(show.getShowId()).sectionId(f.sec1().getSectionId()).price(BigDecimal.valueOf(250)).build());
        showSectionPriceRepository.save(ShowSectionPrice.builder()
                .showId(show.getShowId()).sectionId(f.sec2().getSectionId()).price(BigDecimal.valueOf(180)).build());

        // Acquire hold -> customer activity freezes fromDate/toDate AND bookingStartDate
        holdService.acquireHold(show.getShowId(), f.customer().getUserId(), List.of(f.seat1().getSeatId()));
        assertThatThrownBy(() -> scheduleService.updateSchedule(draft.getScheduleId(), UpdateScheduleRequest.builder()
                .fromDate(today.plusDays(6))
                .toDate(today.plusDays(12))
                .bookingStartDate(today.plusDays(3)).build(), f.host().getUserId(), false))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> scheduleService.updateSchedule(draft.getScheduleId(), UpdateScheduleRequest.builder()
                .bookingStartDate(today.minusDays(3)).build(), f.host().getUserId(), false))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    @DisplayName("2. Schedule deactivate MAINTENANCE (idempotent + pending payment completes) vs CANCEL_ALL_SHOWS & reactivate")
    void scheduleDeactivateModesAndReactivation() {
        Fixture f = createBaseFixture();
        LocalDate today = LocalDate.now(clock);
        Schedule sched = createActiveScheduleAndShowSetup(f, today, today.plusDays(7), today);

        ShowResponse scheduledShow = showService.createShow(CreateShowRequest.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(f.movie().getMovieId())
                .movieReleaseId(f.release().getId().getMovieReleaseId())
                .auditoriumId(f.auditorium().getAuditoriumId())
                .projectionId(f.projection().getProjectionId())
                .showDate(today.plusDays(2))
                .showStartTime(LocalTime.of(14, 0))
                .build(), f.host().getUserId(), false);
        registry.registerShow(scheduledShow.getShowId());
        registry.registerShowInventoryCache(scheduledShow.getShowId());

        Show completedShow = showRepository.save(Show.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(f.movie().getMovieId())
                .movieReleaseId(f.release().getId().getMovieReleaseId())
                .auditoriumId(f.auditorium().getAuditoriumId())
                .projectionId(f.projection().getProjectionId())
                .showDate(today.minusDays(1))
                .showStartTime(LocalTime.of(10, 0))
                .showStatus(ShowStatus.COMPLETED)
                .build());
        registry.registerShow(completedShow.getShowId());
        registry.registerShowInventoryCache(completedShow.getShowId());

        showSectionPriceRepository.save(ShowSectionPrice.builder()
                .showId(scheduledShow.getShowId()).sectionId(f.sec1().getSectionId()).price(BigDecimal.valueOf(250)).build());
        showSectionPriceRepository.save(ShowSectionPrice.builder()
                .showId(scheduledShow.getShowId()).sectionId(f.sec2().getSectionId()).price(BigDecimal.valueOf(180)).build());

        HoldResponse holdPending = holdService.acquireHold(scheduledShow.getShowId(), f.customer().getUserId(), List.of(f.seat1().getSeatId()));
        BookingResponse pendingBooking = bookingService.createBooking(scheduledShow.getShowId(),
                new CreateBookingRequest(holdPending.getHoldId()), f.customer().getUserId());
        PaymentResponse initiated = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(pendingBooking.getBookingId()).build(),
                f.customer().getUserId(), "maint-key-1");

        HoldResponse holdConfirmed = holdService.acquireHold(scheduledShow.getShowId(), f.customer().getUserId(), List.of(f.seat2().getSeatId()));
        BookingResponse confirmedBooking = bookingService.createBooking(scheduledShow.getShowId(),
                new CreateBookingRequest(holdConfirmed.getHoldId()), f.customer().getUserId());
        PaymentResponse pConfirmed = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(confirmedBooking.getBookingId()).build(),
                f.customer().getUserId(), "maint-key-2");
        paymentService.simulatePaymentOutcome(pConfirmed.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build(),
                f.customer().getUserId());

        // MAINTENANCE transitions ACTIVE -> INACTIVE without cancelling shows/bookings and records notification once for CONFIRMED booking
        ScheduleResponse maint = scheduleService.deactivateSchedule(sched.getScheduleId(),
                new DeactivateScheduleRequest(ScheduleDeactivationMode.MAINTENANCE, null),
                f.host().getUserId(), false);
        assertThat(maint.getScheduleStatus()).isEqualTo(ScheduleStatus.INACTIVE);
        assertThat(showRepository.findById(scheduledShow.getShowId()).orElseThrow().getShowStatus())
                .isEqualTo(ShowStatus.SCHEDULED);

        // Repeat MAINTENANCE is idempotent with NO duplicate notification
        scheduleService.deactivateSchedule(sched.getScheduleId(),
                new DeactivateScheduleRequest(ScheduleDeactivationMode.MAINTENANCE, null),
                f.host().getUserId(), false);
        verify(notificationService, times(1)).sendScheduleMaintenanceNotification(
                confirmedBooking.getBookingId(), sched.getScheduleId(), confirmedBooking.getBookingReference());

        // Existing PENDING_PAYMENT completes to CONFIRMED while schedule is INACTIVE in MAINTENANCE
        PaymentResponse succeeded = paymentService.simulatePaymentOutcome(initiated.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build(),
                f.customer().getUserId());
        assertThat(succeeded.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(bookingRepository.findById(pendingBooking.getBookingId()).orElseThrow().getBookingStatus())
                .isEqualTo(BookingStatus.CONFIRMED);

        // Escalate INACTIVE -> CANCEL_ALL_SHOWS cancels SCHEDULED show (and refunds CONFIRMED booking) while leaving COMPLETED show untouched
        scheduleService.deactivateSchedule(sched.getScheduleId(),
                new DeactivateScheduleRequest(ScheduleDeactivationMode.CANCEL_ALL_SHOWS, "Renovation required"),
                f.host().getUserId(), false);

        assertThat(showRepository.findById(scheduledShow.getShowId()).orElseThrow().getShowStatus())
                .isEqualTo(ShowStatus.CANCELLED);
        assertThat(showRepository.findById(completedShow.getShowId()).orElseThrow().getShowStatus())
                .isEqualTo(ShowStatus.COMPLETED);
        assertThat(bookingRepository.findById(pendingBooking.getBookingId()).orElseThrow().getBookingStatus())
                .isEqualTo(BookingStatus.CANCELLED);
        Payment payment = paymentRepository.findById(succeeded.getPaymentId()).orElseThrow();
        assertThat(payment.getRefundStatus()).isIn(RefundStatus.REQUIRED, RefundStatus.COMPLETED);

        // Reactivate INACTIVE -> ACTIVE succeeds & second reactivate is idempotent
        ScheduleResponse reactivated = scheduleService.reactivateSchedule(sched.getScheduleId(), f.host().getUserId(), false);
        assertThat(reactivated.getScheduleStatus()).isEqualTo(ScheduleStatus.ACTIVE);
        ScheduleResponse idempotentReactivate = scheduleService.reactivateSchedule(sched.getScheduleId(), f.host().getUserId(), false);
        assertThat(idempotentReactivate.getScheduleStatus()).isEqualTo(ScheduleStatus.ACTIVE);

        // EXPIRED schedule cannot reactivate
        jdbcTemplate.update("UPDATE schedules SET schedule_status = 'EXPIRED', from_date = ?, to_date = ? WHERE schedule_id = ?",
                today.minusDays(8), today.minusDays(2), sched.getScheduleId());
        assertThatThrownBy(() -> scheduleService.reactivateSchedule(sched.getScheduleId(), f.host().getUserId(), false))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    @DisplayName("3. Customer show browsing returns [] / 404 on non-ACTIVE schedule while owning HOST and ADMIN see full management view")
    void customerBrowsingVsOwnerAdminVisibility() throws Exception {
        Fixture f = createBaseFixture();
        User otherHost = createUser(UserRole.HOST);
        LocalDate today = LocalDate.now(clock);
        Schedule sched = createActiveScheduleAndShowSetup(f, today, today.plusDays(7), today);

        ShowResponse show = showService.createShow(CreateShowRequest.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(f.movie().getMovieId())
                .movieReleaseId(f.release().getId().getMovieReleaseId())
                .auditoriumId(f.auditorium().getAuditoriumId())
                .projectionId(f.projection().getProjectionId())
                .showDate(today.plusDays(2))
                .showStartTime(LocalTime.of(19, 0))
                .build(), f.host().getUserId(), false);
        registry.registerShow(show.getShowId());
        registry.registerShowInventoryCache(show.getShowId());

        // Move schedule to INACTIVE
        scheduleService.deactivateSchedule(sched.getScheduleId(),
                new DeactivateScheduleRequest(ScheduleDeactivationMode.MAINTENANCE, null),
                f.host().getUserId(), false);

        // Customer & non-owner see [] on list and 404 on single show / inventory
        mockMvc.perform(get("/api/schedules/{scheduleId}/shows", sched.getScheduleId()).with(auth(f.customer())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
        mockMvc.perform(get("/api/shows/{showId}", show.getShowId()).with(auth(f.customer())))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/shows/{showId}", show.getShowId()).with(auth(otherHost)))
                .andExpect(status().isNotFound());

        // Owning HOST and ADMIN see 200 OK on list, single show, and inventory
        mockMvc.perform(get("/api/schedules/{scheduleId}/shows", sched.getScheduleId()).with(auth(f.host())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].showId").value(show.getShowId()));
        mockMvc.perform(get("/api/shows/{showId}", show.getShowId()).with(auth(f.host())))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/shows/{showId}/inventory", show.getShowId()).with(auth(f.host())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.showId").value(show.getShowId()));
        mockMvc.perform(get("/api/shows/{showId}/inventory", show.getShowId()).with(auth(f.admin())))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("4. Theatre deactivation allows completion of existing pending payments & preserves CONFIRMED tickets while blocking new holds/bookings")
    void theatreDeactivationPreservesInFlightPaymentsAndHistoricalTickets() {
        Fixture f = createBaseFixture();
        LocalDate today = LocalDate.now(clock);
        Schedule sched = createActiveScheduleAndShowSetup(f, today, today.plusDays(7), today);

        ShowResponse show = showService.createShow(CreateShowRequest.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(f.movie().getMovieId())
                .movieReleaseId(f.release().getId().getMovieReleaseId())
                .auditoriumId(f.auditorium().getAuditoriumId())
                .projectionId(f.projection().getProjectionId())
                .showDate(today.plusDays(2))
                .showStartTime(LocalTime.of(20, 0))
                .build(), f.host().getUserId(), false);
        registry.registerShow(show.getShowId());
        registry.registerShowInventoryCache(show.getShowId());
        showSectionPriceRepository.save(ShowSectionPrice.builder()
                .showId(show.getShowId()).sectionId(f.sec1().getSectionId()).price(BigDecimal.valueOf(300)).build());
        showSectionPriceRepository.save(ShowSectionPrice.builder()
                .showId(show.getShowId()).sectionId(f.sec2().getSectionId()).price(BigDecimal.valueOf(200)).build());

        // Seat1 -> PENDING_PAYMENT with initiated payment
        HoldResponse h1 = holdService.acquireHold(show.getShowId(), f.customer().getUserId(), List.of(f.seat1().getSeatId()));
        BookingResponse pendingBooking = bookingService.createBooking(show.getShowId(), new CreateBookingRequest(h1.getHoldId()), f.customer().getUserId());
        PaymentResponse initiated = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(pendingBooking.getBookingId()).build(),
                f.customer().getUserId(), "deact-pay-1");

        // Seat2 -> Unconverted active hold
        HoldResponse activeHold = holdService.acquireHold(show.getShowId(), f.customer().getUserId(), List.of(f.seat2().getSeatId()));

        // Seat3 -> Already CONFIRMED + ACTIVE ticket before theatre deactivation
        HoldResponse h3 = holdService.acquireHold(show.getShowId(), f.customer().getUserId(), List.of(f.seat3().getSeatId()));
        BookingResponse confirmedBefore = bookingService.createBooking(show.getShowId(), new CreateBookingRequest(h3.getHoldId()), f.customer().getUserId());
        PaymentResponse p3 = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(confirmedBefore.getBookingId()).build(),
                f.customer().getUserId(), "deact-pay-3");
        paymentService.simulatePaymentOutcome(p3.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build(), f.customer().getUserId());
        TicketResponse ticketBefore = ticketService.getTicketByBookingId(confirmedBefore.getBookingId(), f.customer().getUserId(), false);
        assertThat(ticketBefore.getStatus()).isEqualTo(TicketStatus.ACTIVE);

        // Deactivate theatre despite SCHEDULED show, holds, and bookings
        theatreService.deactivateTheatre(f.theatre().getTheatreId(), f.host().getUserId(), false);
        assertThat(showRepository.findById(show.getShowId()).orElseThrow().getShowStatus()).isEqualTo(ShowStatus.SCHEDULED);

        // Unconverted hold retains expiry / inventory HELD, but cannot convert into booking while theatre is INACTIVE
        assertThatThrownBy(() -> bookingService.createBooking(show.getShowId(), new CreateBookingRequest(activeHold.getHoldId()), f.customer().getUserId()))
                .isInstanceOf(ConflictException.class);

        // Existing PENDING_PAYMENT completes normally while theatre is INACTIVE
        PaymentResponse succeeded = paymentService.simulatePaymentOutcome(initiated.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build(), f.customer().getUserId());
        assertThat(succeeded.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(bookingRepository.findById(pendingBooking.getBookingId()).orElseThrow().getBookingStatus())
                .isEqualTo(BookingStatus.CONFIRMED);

        // Historical tickets remain retrievable, printable (PDF), and verifiable while parent Theatre is INACTIVE
        byte[] pdf = ticketService.generateTicketPdf(confirmedBefore.getBookingId(), f.customer().getUserId(), false);
        assertThat(pdf).isNotEmpty();
        TicketVerifyResponse verified = ticketService.verifyTicket(ticketBefore.getTicketNumber());
        assertThat(verified.isValid()).isTrue();
        assertThat(verified.getTicketStatus()).isEqualTo(TicketStatus.ACTIVE);
    }

    @Test
    @DisplayName("5. Cross-resource Movie/Release/Projection deactivation guards & BookingSeat snapshot immutability + Multi-seat hold release")
    void crossResourceGuardsPartialPricingAndMultiSeatHoldRelease() throws Exception {
        Fixture f = createBaseFixture();
        LocalDate today = LocalDate.now(clock);
        Schedule sched = createActiveScheduleAndShowSetup(f, today, today.plusDays(7), today);

        // Show 1: COMPLETED with confirmed booking
        Show completedShow = showRepository.save(Show.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(f.movie().getMovieId())
                .movieReleaseId(f.release().getId().getMovieReleaseId())
                .auditoriumId(f.auditorium().getAuditoriumId())
                .projectionId(f.projection().getProjectionId())
                .showDate(today.minusDays(1))
                .showStartTime(LocalTime.of(12, 0))
                .showStatus(ShowStatus.COMPLETED)
                .build());
        registry.registerShow(completedShow.getShowId());
        registry.registerShowInventoryCache(completedShow.getShowId());
        // Save a direct CONFIRMED booking on completedShow to test historical COMPLETED guard behavior
        com.cineswift.booking.internal.entity.Booking confirmedHist = bookingRepository.save(
                com.cineswift.booking.internal.entity.Booking.builder()
                        .bookingReference("BKG-HIST-" + UUID.randomUUID().toString().substring(0, 6))
                        .holdId(UUID.randomUUID().toString())
                        .userId(f.customer().getUserId())
                        .showId(completedShow.getShowId())
                        .bookingStatus(BookingStatus.CONFIRMED)
                        .totalAmount(BigDecimal.valueOf(180))
                        .paymentDeadline(clock.instant().minusSeconds(60))
                        .bookingTime(clock.instant().minusSeconds(3600))
                        .build());
        registry.registerBooking(confirmedHist.getBookingId());

        // Projection deactivation IS allowed when only COMPLETED show + CONFIRMED booking exist
        projectionService.deactivateProjection(f.projection().getProjectionId());
        assertThat(projectionService.getProjectionById(f.projection().getProjectionId(), true).getProjectionStatus())
                .isEqualTo(ProjectionStatus.INACTIVE);
        projectionService.reactivateProjection(f.projection().getProjectionId());

        // Movie & MovieRelease deactivation BLOCKED when COMPLETED show has a CONFIRMED booking
        assertThatThrownBy(() -> movieService.deactivateMovie(f.movie().getMovieId()))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> movieReleaseService.deactivateMovieRelease(f.movie().getMovieId(), f.release().getId().getMovieReleaseId()))
                .isInstanceOf(ConflictException.class);

        // Partial PUT/PATCH pricing preserves unmentioned section & preserves existing BookingSeat price snapshot
        ShowResponse futureShow = showService.createShow(CreateShowRequest.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(f.movie().getMovieId())
                .movieReleaseId(f.release().getId().getMovieReleaseId())
                .auditoriumId(f.auditorium().getAuditoriumId())
                .projectionId(f.projection().getProjectionId())
                .showDate(today.plusDays(3))
                .showStartTime(LocalTime.of(21, 0))
                .build(), f.host().getUserId(), false);
        registry.registerShow(futureShow.getShowId());
        registry.registerShowInventoryCache(futureShow.getShowId());
        showSectionPriceRepository.save(ShowSectionPrice.builder()
                .showId(futureShow.getShowId()).sectionId(f.sec1().getSectionId()).price(BigDecimal.valueOf(350)).build());
        showSectionPriceRepository.save(ShowSectionPrice.builder()
                .showId(futureShow.getShowId()).sectionId(f.sec2().getSectionId()).price(BigDecimal.valueOf(200)).build());

        // Book seat3 (in sec2) at 200.00
        HoldResponse h3 = holdService.acquireHold(futureShow.getShowId(), f.customer().getUserId(), List.of(f.seat3().getSeatId()));
        BookingResponse b3 = bookingService.createBooking(futureShow.getShowId(), new CreateBookingRequest(h3.getHoldId()), f.customer().getUserId());

        // Partial PATCH updates sec2 to 275.00 without touching sec1 (350.00)
        String patchJson = String.format("{\"sections\":[{\"sectionId\":%d,\"price\":275.00}]}", f.sec2().getSectionId());
        mockMvc.perform(patch("/api/shows/{showId}/pricing", futureShow.getShowId())
                        .with(auth(f.host()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(patchJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        List<ShowSectionPrice> updatedPrices = showSectionPriceRepository.findByShowIdOrderBySectionIdAsc(futureShow.getShowId());
        assertThat(updatedPrices).anySatisfy(p -> {
            if (p.getSectionId().equals(f.sec1().getSectionId())) assertThat(p.getPrice()).isEqualByComparingTo("350.00");
            if (p.getSectionId().equals(f.sec2().getSectionId())) assertThat(p.getPrice()).isEqualByComparingTo("275.00");
        });

        // BookingSeat snapshot stays 200.00
        BookingSeat snapshotSeat = bookingSeatRepository.findByBookingId(b3.getBookingId()).getFirst();
        assertThat(snapshotSeat.getPrice()).isEqualByComparingTo("200.00");

        // Multi-seat hold group release when one held seat (seat1) is deactivated
        HoldResponse multiHold = holdService.acquireHold(futureShow.getShowId(), f.customer().getUserId(),
                List.of(f.seat1().getSeatId(), f.seat2().getSeatId()));
        assertThat(showInventoryRepository.findByShowIdAndSeatId(futureShow.getShowId(), f.seat1().getSeatId())
                .orElseThrow().getStatus()).isEqualTo(ShowInventoryStatus.HELD);

        seatService.deactivateSeat(f.seat1().getSeatId(), f.host().getUserId(), false);

        ShowInventory inv1 = showInventoryRepository.findByShowIdAndSeatId(futureShow.getShowId(), f.seat1().getSeatId()).orElseThrow();
        ShowInventory inv2 = showInventoryRepository.findByShowIdAndSeatId(futureShow.getShowId(), f.seat2().getSeatId()).orElseThrow();
        assertThat(inv1.getStatus()).isEqualTo(ShowInventoryStatus.INACTIVE);
        assertThat(inv1.getHoldId()).isNull();
        assertThat(inv2.getStatus()).isEqualTo(ShowInventoryStatus.AVAILABLE);
        assertThat(inv2.getHoldId()).isNull();
    }

    @Test
    @DisplayName("Schedule visibility: owning HOST & ADMIN see all statuses on active/inactive theatres; CUSTOMER & non-owning HOST see only ACTIVE schedules on ACTIVE theatres")
    void getSchedulesByTheatre_managementAndPublicVisibilityAcrossActiveAndInactiveTheatre() throws Exception {
        Fixture f = createBaseFixture();
        User otherHost = createUser(UserRole.HOST);

        Schedule sActive = scheduleRepository.save(Schedule.builder()
                .theatreId(f.theatre().getTheatreId())
                .fromDate(LocalDate.of(2026, 10, 16))
                .toDate(LocalDate.of(2026, 10, 22))
                .bookingStartDate(LocalDate.of(2026, 10, 12))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        Schedule sInactive = scheduleRepository.save(Schedule.builder()
                .theatreId(f.theatre().getTheatreId())
                .fromDate(LocalDate.of(2026, 10, 23))
                .toDate(LocalDate.of(2026, 10, 29))
                .bookingStartDate(LocalDate.of(2026, 10, 19))
                .scheduleStatus(ScheduleStatus.INACTIVE)
                .build());
        Schedule sDraft = scheduleRepository.save(Schedule.builder()
                .theatreId(f.theatre().getTheatreId())
                .fromDate(LocalDate.of(2026, 10, 30))
                .toDate(LocalDate.of(2026, 11, 5))
                .bookingStartDate(LocalDate.of(2026, 10, 26))
                .scheduleStatus(ScheduleStatus.DRAFT)
                .build());
        Schedule sExpired = scheduleRepository.save(Schedule.builder()
                .theatreId(f.theatre().getTheatreId())
                .fromDate(LocalDate.of(2026, 10, 2))
                .toDate(LocalDate.of(2026, 10, 8))
                .bookingStartDate(LocalDate.of(2026, 9, 28))
                .scheduleStatus(ScheduleStatus.EXPIRED)
                .build());
        registry.registerSchedule(sActive.getScheduleId());
        registry.registerSchedule(sInactive.getScheduleId());
        registry.registerSchedule(sDraft.getScheduleId());
        registry.registerSchedule(sExpired.getScheduleId());

        Long movieId = f.movie().getMovieId();
        Long releaseId = f.release().getId().getMovieReleaseId();
        for (Schedule schedule : List.of(sActive, sInactive, sDraft, sExpired)) {
            scheduleMovieReleaseRepository.save(ScheduleMovieRelease.builder()
                    .id(new ScheduleMovieReleaseId(schedule.getScheduleId(), movieId, releaseId))
                    .schedule(schedule)
                    .build());
            registry.registerScheduleMovieRelease(schedule.getScheduleId(), movieId, releaseId);
        }

        Long theatreId = f.theatre().getTheatreId();

        // While ACTIVE: CUSTOMER & non-owning HOST see ONLY ACTIVE schedules on list/direct/movie-releases endpoints
        for (User publicCaller : List.of(f.customer(), otherHost)) {
            mockMvc.perform(get("/api/schedules").param("theatreId", theatreId.toString()).with(auth(publicCaller)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(1))
                    .andExpect(jsonPath("$[0].scheduleId").value(sActive.getScheduleId()))
                    .andExpect(jsonPath("$[0].scheduleStatus").value("ACTIVE"));
            mockMvc.perform(get("/api/schedules/theatre/{theatreId}", theatreId).with(auth(publicCaller)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(1))
                    .andExpect(jsonPath("$[0].scheduleId").value(sActive.getScheduleId()));

            mockMvc.perform(get("/api/schedules/{scheduleId}", sActive.getScheduleId()).with(auth(publicCaller)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.scheduleStatus").value("ACTIVE"));
            mockMvc.perform(get("/api/schedules/{scheduleId}/movie-releases", sActive.getScheduleId()).with(auth(publicCaller)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(1));

            for (Schedule hidden : List.of(sInactive, sDraft, sExpired)) {
                mockMvc.perform(get("/api/schedules/{scheduleId}", hidden.getScheduleId()).with(auth(publicCaller)))
                        .andExpect(status().isNotFound());
                mockMvc.perform(get("/api/schedules/{scheduleId}/movie-releases", hidden.getScheduleId()).with(auth(publicCaller)))
                        .andExpect(status().isNotFound());
            }
        }

        // While ACTIVE: owning HOST & ADMIN see ALL 4 statuses (ACTIVE, INACTIVE, DRAFT, EXPIRED)
        for (User mgr : List.of(f.host(), f.admin())) {
            mockMvc.perform(get("/api/schedules").param("theatreId", theatreId.toString()).with(auth(mgr)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(4));
            mockMvc.perform(get("/api/schedules/theatre/{theatreId}", theatreId).with(auth(mgr)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(4));
            for (Schedule s : List.of(sActive, sInactive, sDraft, sExpired)) {
                mockMvc.perform(get("/api/schedules/{scheduleId}", s.getScheduleId()).with(auth(mgr)))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.scheduleStatus").value(s.getScheduleStatus().name()));
                mockMvc.perform(get("/api/schedules/{scheduleId}/movie-releases", s.getScheduleId()).with(auth(mgr)))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.length()").value(1));
            }
        }

        // Internal unfiltered lookup remains intact for non-ACTIVE schedules (internal workflows)
        assertThat(scheduleService.getScheduleById(sDraft.getScheduleId()).getScheduleStatus())
                .isEqualTo(ScheduleStatus.DRAFT);
        assertThat(scheduleService.getScheduleById(sExpired.getScheduleId()).getScheduleStatus())
                .isEqualTo(ScheduleStatus.EXPIRED);

        // Deactivate Theatre -> INACTIVE
        theatreService.deactivateTheatre(theatreId, f.host().getUserId(), false);

        // Owning HOST & ADMIN still see all 4 schedules and releases on INACTIVE Theatre
        for (User mgr : List.of(f.host(), f.admin())) {
            mockMvc.perform(get("/api/schedules").param("theatreId", theatreId.toString()).with(auth(mgr)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(4));
            mockMvc.perform(get("/api/schedules/theatre/{theatreId}", theatreId).with(auth(mgr)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(4));
            for (Schedule s : List.of(sActive, sInactive, sDraft, sExpired)) {
                mockMvc.perform(get("/api/schedules/{scheduleId}", s.getScheduleId()).with(auth(mgr)))
                        .andExpect(status().isOk());
                mockMvc.perform(get("/api/schedules/{scheduleId}/movie-releases", s.getScheduleId()).with(auth(mgr)))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.length()").value(1));
            }
        }

        // Non-owning HOST & CUSTOMER get 404 across list, direct GET, and /movie-releases (even for sActive) once Theatre is INACTIVE
        for (User publicCaller : List.of(f.customer(), otherHost)) {
            mockMvc.perform(get("/api/schedules").param("theatreId", theatreId.toString()).with(auth(publicCaller)))
                    .andExpect(status().isNotFound());
            mockMvc.perform(get("/api/schedules/theatre/{theatreId}", theatreId).with(auth(publicCaller)))
                    .andExpect(status().isNotFound());
            for (Schedule s : List.of(sActive, sInactive, sDraft, sExpired)) {
                mockMvc.perform(get("/api/schedules/{scheduleId}", s.getScheduleId()).with(auth(publicCaller)))
                        .andExpect(status().isNotFound());
                mockMvc.perform(get("/api/schedules/{scheduleId}/movie-releases", s.getScheduleId()).with(auth(publicCaller)))
                        .andExpect(status().isNotFound());
            }
        }
    }
}
