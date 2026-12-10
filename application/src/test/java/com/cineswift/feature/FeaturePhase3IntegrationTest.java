package com.cineswift.feature;

import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.dto.booking.CreateBookingRequest;
import com.cineswift.booking.api.dto.hold.CreateHoldRequest;
import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.dto.pricing.ReplaceShowPricingRequest;
import com.cineswift.booking.api.dto.pricing.SectionPriceItemRequest;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.booking.api.service.ShowPricingService;

import com.cineswift.movie.api.model.MovieReleaseStatus;
import com.cineswift.movie.internal.cloudinary.CloudinaryStorageClient;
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
import com.cineswift.payment.api.model.PaymentStatus;
import com.cineswift.payment.api.model.RefundStatus;
import com.cineswift.payment.internal.entity.Payment;
import com.cineswift.payment.internal.repository.PaymentRepository;
import com.cineswift.schedule.api.dto.AddMovieReleaseToScheduleRequest;
import com.cineswift.schedule.api.dto.CreateScheduleRequest;
import com.cineswift.schedule.api.dto.ScheduleResponse;
import com.cineswift.schedule.api.service.ScheduleService;
import com.cineswift.show.api.dto.CreateShowRequest;
import com.cineswift.show.api.dto.ShowResponse;
import com.cineswift.show.api.service.ShowService;
import com.cineswift.test.util.TestFixtureRegistry;
import com.cineswift.theatre.api.model.AuditoriumStatus;
import com.cineswift.theatre.api.model.SeatStatus;
import com.cineswift.theatre.api.model.SectionStatus;
import com.cineswift.theatre.api.model.TheatreStatus;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
public class FeaturePhase3IntegrationTest {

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
    @Autowired private ScheduleService scheduleService;
    @Autowired private ShowService showService;
    @Autowired private ShowPricingService showPricingService;
    @Autowired private HoldService holdService;
    @Autowired private BookingService bookingService;

    @Autowired private PaymentRepository paymentRepository;

    @Autowired private Clock clock;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private ObjectProvider<TestFixtureRegistry> registryProvider;

    @MockitoBean
    private CloudinaryStorageClient cloudinaryStorageClient;

    private TestFixtureRegistry registry;

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();
        when(cloudinaryStorageClient.isEnabled()).thenReturn(false);
    }

    @AfterEach
    void tearDown() {
        if (registry == null) return;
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
                .userEmail(role.name().toLowerCase() + "_" + UUID.randomUUID().toString().substring(0, 8) + "@phase3.com")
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

    @Test
    @DisplayName("GET /api/users: admin user management with search, role and status filtering")
    void testAdminUserSearchAndFilters() throws Exception {
        User admin = createUser(UserRole.ADMIN);
        User customer = createUser(UserRole.CUSTOMER);
        User host = createUser(UserRole.HOST);

        // Anonymous -> 401
        mockMvc.perform(get("/api/users"))
                .andExpect(status().isUnauthorized());

        // Customer -> 403
        mockMvc.perform(get("/api/users").with(auth(customer)))
                .andExpect(status().isForbidden());

        // Host -> 403
        mockMvc.perform(get("/api/users").with(auth(host)))
                .andExpect(status().isForbidden());

        // Admin search by host email
        mockMvc.perform(get("/api/users")
                        .with(auth(admin))
                        .param("search", host.getUserEmail()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].email", is(host.getUserEmail())))
                .andExpect(jsonPath("$.content[0].role", is("HOST")));

        // Admin filter by role=HOST
        mockMvc.perform(get("/api/users")
                        .with(auth(admin))
                        .param("role", "HOST"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].role", is("HOST")));
    }

    private BookingResponse createBookingFixture(User host, User customer) {
        String uid = UUID.randomUUID().toString().substring(0, 6);

        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Phase3 Cinema " + uid).city("Delhi").state("DL").locality("CP").addressLine("Connaught Place").pincode("110001").theatreStatus(TheatreStatus.ACTIVE)
                .theatreLatitude(28.6).theatreLongitude(77.2).ownerUserId(host.getUserId()).build());
        registry.registerTheatre(theatre.getTheatreId());

        Auditorium aud = auditoriumRepository.save(Auditorium.builder()
                .theatre(theatre).auditoriumName("Audi 1").rows(10).columns(10).auditoriumStatus(AuditoriumStatus.ACTIVE).build());
        registry.registerAuditorium(aud.getAuditoriumId());

        Section sec = sectionRepository.save(Section.builder()
                .auditorium(aud).sectionName("Regular").sectionStatus(SectionStatus.ACTIVE).build());
        registry.registerSection(sec.getSectionId());

        Seat seat = seatRepository.save(Seat.builder()
                .section(sec).rowName("A").seatPosition(1).gridRow(0).gridCol(0).seatStatus(SeatStatus.ACTIVE).build());
        registry.registerSeat(seat.getSeatId());

        Language lang = languageRepository.save(Language.builder().languageName("Hindi " + uid).build());
        Certificate cert = certificateRepository.save(Certificate.builder().certificateSymbol("UA " + uid).certificateDescription("Parental").build());
        Movie movie = movieRepository.save(Movie.builder().movieTitle("Phase3 Movie " + uid).movieDescription("Desc").build());
        Projection proj = projectionRepository.save(Projection.builder().projectionName("2D " + uid).build());

        registry.registerLanguage(lang.getLanguageId());
        registry.registerCertificate(cert.getCertificateId());
        registry.registerMovie(movie.getMovieId());
        registry.registerProjection(proj.getProjectionId());

        movieProjectionRepository.save(MovieProjection.builder()
                .id(new MovieProjectionId(movie.getMovieId(), proj.getProjectionId()))
                .movie(movie).projection(proj).build());

        movieReleaseRepository.save(MovieRelease.builder()
                .id(new MovieReleaseId(movie.getMovieId(), 1L))
                .movie(movie).language(lang).certificate(cert)
                .releaseDate(LocalDate.now(clock))
                .movieDuration(120)
                .releaseStatus(MovieReleaseStatus.ACTIVE)
                .build());

        LocalDate today = LocalDate.now(clock);
        LocalDate friday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.FRIDAY));
        LocalDate thursday = friday.plusDays(6);

        ScheduleResponse sched = scheduleService.createSchedule(CreateScheduleRequest.builder()
                .theatreId(theatre.getTheatreId())
                .fromDate(friday)
                .toDate(thursday)
                .bookingStartDate(friday)
                .build(), host.getUserId(), false);
        registry.registerSchedule(sched.getScheduleId());

        scheduleService.addMovieReleaseToSchedule(sched.getScheduleId(),
                AddMovieReleaseToScheduleRequest.builder()
                        .movieId(movie.getMovieId())
                        .movieReleaseId(1L)
                        .build(), host.getUserId(), false);

        scheduleService.publishSchedule(sched.getScheduleId(), host.getUserId(), false);

        ShowResponse show = showService.createShow(CreateShowRequest.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(movie.getMovieId())
                .movieReleaseId(1L)
                .auditoriumId(aud.getAuditoriumId())
                .projectionId(proj.getProjectionId())
                .showDate(friday.plusDays(1))
                .showStartTime(LocalTime.of(15, 0))
                .build(), host.getUserId(), false);
        registry.registerShow(show.getShowId());
        registry.registerShowInventory(show.getShowId());
        registry.registerShowInventoryCache(show.getShowId());

        showPricingService.replaceShowPricing(show.getShowId(),
                ReplaceShowPricingRequest.builder()
                        .sections(List.of(SectionPriceItemRequest.builder().sectionId(sec.getSectionId()).price(new BigDecimal("200.00")).build()))
                        .build(),
                host.getUserId(), false);

        HoldResponse hold = holdService.acquireHold(show.getShowId(), customer.getUserId(), List.of(seat.getSeatId()));
        BookingResponse booking = bookingService.createBooking(show.getShowId(), CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customer.getUserId());
        registry.registerBooking(booking.getBookingId());
        return booking;
    }

    @Test
    @DisplayName("GET /api/admin/bookings: admin cross-theatre booking discovery with filtering")
    void testAdminBookingsSearchAndFilters() throws Exception {
        User admin = createUser(UserRole.ADMIN);
        User host = createUser(UserRole.HOST);
        User customer = createUser(UserRole.CUSTOMER);
        String uid = UUID.randomUUID().toString().substring(0, 6);

        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("AdminBookings Cinema " + uid).city("Delhi").state("DL").locality("CP").addressLine("Connaught Place").pincode("110001").theatreStatus(TheatreStatus.ACTIVE)
                .theatreLatitude(28.6).theatreLongitude(77.2).ownerUserId(host.getUserId()).build());
        registry.registerTheatre(theatre.getTheatreId());

        Auditorium aud = auditoriumRepository.save(Auditorium.builder()
                .theatre(theatre).auditoriumName("Audi 1").rows(10).columns(10).auditoriumStatus(AuditoriumStatus.ACTIVE).build());
        registry.registerAuditorium(aud.getAuditoriumId());

        Section sec = sectionRepository.save(Section.builder()
                .auditorium(aud).sectionName("Regular").sectionStatus(SectionStatus.ACTIVE).build());
        registry.registerSection(sec.getSectionId());

        Seat seat = seatRepository.save(Seat.builder()
                .section(sec).rowName("A").seatPosition(1).gridRow(0).gridCol(0).seatStatus(SeatStatus.ACTIVE).build());
        registry.registerSeat(seat.getSeatId());

        Language lang = languageRepository.save(Language.builder().languageName("Hindi " + uid).build());
        Certificate cert = certificateRepository.save(Certificate.builder().certificateSymbol("UA " + uid).certificateDescription("Parental").build());
        Movie movie = movieRepository.save(Movie.builder().movieTitle("Admin Movie " + uid).movieDescription("Desc").build());
        Projection proj = projectionRepository.save(Projection.builder().projectionName("2D " + uid).build());

        registry.registerLanguage(lang.getLanguageId());
        registry.registerCertificate(cert.getCertificateId());
        registry.registerMovie(movie.getMovieId());
        registry.registerProjection(proj.getProjectionId());

        movieProjectionRepository.save(MovieProjection.builder()
                .id(new MovieProjectionId(movie.getMovieId(), proj.getProjectionId()))
                .movie(movie).projection(proj).build());

        movieReleaseRepository.save(MovieRelease.builder()
                .id(new MovieReleaseId(movie.getMovieId(), 1L))
                .movie(movie).language(lang).certificate(cert)
                .releaseDate(LocalDate.now(clock))
                .movieDuration(120)
                .releaseStatus(MovieReleaseStatus.ACTIVE)
                .build());

        LocalDate today = LocalDate.now(clock);
        LocalDate friday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.FRIDAY));
        LocalDate thursday = friday.plusDays(6);

        ScheduleResponse sched = scheduleService.createSchedule(CreateScheduleRequest.builder()
                .theatreId(theatre.getTheatreId())
                .fromDate(friday)
                .toDate(thursday)
                .bookingStartDate(friday)
                .build(), host.getUserId(), false);
        registry.registerSchedule(sched.getScheduleId());

        scheduleService.addMovieReleaseToSchedule(sched.getScheduleId(),
                AddMovieReleaseToScheduleRequest.builder()
                        .movieId(movie.getMovieId())
                        .movieReleaseId(1L)
                        .build(), host.getUserId(), false);

        scheduleService.publishSchedule(sched.getScheduleId(), host.getUserId(), false);

        ShowResponse show = showService.createShow(CreateShowRequest.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(movie.getMovieId())
                .movieReleaseId(1L)
                .auditoriumId(aud.getAuditoriumId())
                .projectionId(proj.getProjectionId())
                .showDate(friday.plusDays(1))
                .showStartTime(LocalTime.of(15, 0))
                .build(), host.getUserId(), false);
        registry.registerShow(show.getShowId());
        registry.registerShowInventory(show.getShowId());
        registry.registerShowInventoryCache(show.getShowId());

        showPricingService.replaceShowPricing(show.getShowId(),
                ReplaceShowPricingRequest.builder()
                        .sections(List.of(SectionPriceItemRequest.builder().sectionId(sec.getSectionId()).price(new BigDecimal("200.00")).build()))
                        .build(),
                host.getUserId(), false);

        HoldResponse hold = holdService.acquireHold(show.getShowId(), customer.getUserId(), List.of(seat.getSeatId()));
        BookingResponse booking = bookingService.createBooking(show.getShowId(), CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customer.getUserId());
        registry.registerBooking(booking.getBookingId());

        // Anonymous -> 401
        mockMvc.perform(get("/api/admin/bookings"))
                .andExpect(status().isUnauthorized());

        // Customer -> 403
        mockMvc.perform(get("/api/admin/bookings").with(auth(customer)))
                .andExpect(status().isForbidden());

        // Admin search by bookingReference
        mockMvc.perform(get("/api/admin/bookings")
                        .with(auth(admin))
                        .param("bookingReference", booking.getBookingReference()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].bookingReference", is(booking.getBookingReference())))
                .andExpect(jsonPath("$.content[0].bookingId", is(booking.getBookingId().intValue())));

        // Admin filter by theatreId
        mockMvc.perform(get("/api/admin/bookings")
                        .with(auth(admin))
                        .param("theatreId", theatre.getTheatreId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.bookingId == " + booking.getBookingId() + ")]").exists());

        // Admin filter by userId
        mockMvc.perform(get("/api/admin/bookings")
                        .with(auth(admin))
                        .param("userId", customer.getUserId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.bookingId == " + booking.getBookingId() + ")]").exists());

        // Admin filter by fromDate and toDate combined with theatreId
        mockMvc.perform(get("/api/admin/bookings")
                        .with(auth(admin))
                        .param("theatreId", theatre.getTheatreId().toString())
                        .param("fromDate", friday.toString())
                        .param("toDate", thursday.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.bookingId == " + booking.getBookingId() + ")]").exists());

        // Admin filter by out-of-range fromDate and toDate -> empty
        mockMvc.perform(get("/api/admin/bookings")
                        .with(auth(admin))
                        .param("theatreId", theatre.getTheatreId().toString())
                        .param("fromDate", friday.plusYears(1).toString())
                        .param("toDate", thursday.plusYears(1).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.bookingId == " + booking.getBookingId() + ")]").doesNotExist());

        // Invalid date range fromDate > toDate -> 400 Bad Request
        mockMvc.perform(get("/api/admin/bookings")
                        .with(auth(admin))
                        .param("fromDate", thursday.toString())
                        .param("toDate", friday.toString()))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("GET /api/admin/payments: admin payment discovery and failedRefundsOnly strictly checks RefundStatus.FAILED")
    void testAdminPaymentsAndFailedRefundsFilter() throws Exception {
        User admin = createUser(UserRole.ADMIN);
        User host = createUser(UserRole.HOST);
        User customer = createUser(UserRole.CUSTOMER);

        BookingResponse b1 = createBookingFixture(host, customer);
        BookingResponse b2 = createBookingFixture(host, customer);

        String idempKey1 = "idemp_" + UUID.randomUUID().toString();
        String idempKey2 = "idemp_" + UUID.randomUUID().toString();

        Payment p1 = paymentRepository.save(Payment.builder()
                .bookingId(b1.getBookingId())
                .userId(customer.getUserId())
                .amount(new BigDecimal("350.00"))
                .status(PaymentStatus.FAILED)
                .refundStatus(RefundStatus.FAILED)
                .automaticRefundAttempts(3)
                .manualRefundAttempts(0)
                .idempotencyKey(idempKey1)
                .createdAt(Instant.now(clock))
                .build());
        registry.registerPayment(p1.getPaymentId());

        Payment p2 = paymentRepository.save(Payment.builder()
                .bookingId(b2.getBookingId())
                .userId(customer.getUserId())
                .amount(new BigDecimal("500.00"))
                .status(PaymentStatus.SUCCEEDED)
                .refundStatus(RefundStatus.NONE)
                .automaticRefundAttempts(0)
                .manualRefundAttempts(0)
                .idempotencyKey(idempKey2)
                .createdAt(Instant.now(clock))
                .build());
        registry.registerPayment(p2.getPaymentId());

        // Anonymous -> 401
        mockMvc.perform(get("/api/admin/payments"))
                .andExpect(status().isUnauthorized());

        // Customer -> 403
        mockMvc.perform(get("/api/admin/payments").with(auth(customer)))
                .andExpect(status().isForbidden());

        // Admin filter failedRefundsOnly=true -> only p1 returned
        mockMvc.perform(get("/api/admin/payments")
                        .with(auth(admin))
                        .param("failedRefundsOnly", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.paymentId == " + p1.getPaymentId() + ")]").exists())
                .andExpect(jsonPath("$.content[?(@.paymentId == " + p2.getPaymentId() + ")]").doesNotExist());

        // Admin filter by paymentStatus=SUCCEEDED -> p2 returned, not p1
        mockMvc.perform(get("/api/admin/payments")
                        .with(auth(admin))
                        .param("paymentStatus", "SUCCEEDED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.paymentId == " + p2.getPaymentId() + ")]").exists())
                .andExpect(jsonPath("$.content[?(@.paymentId == " + p1.getPaymentId() + ")]").doesNotExist());

        // Admin filter by refundStatus=FAILED -> only p1 returned
        mockMvc.perform(get("/api/admin/payments")
                        .with(auth(admin))
                        .param("refundStatus", "FAILED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.paymentId == " + p1.getPaymentId() + ")]").exists())
                .andExpect(jsonPath("$.content[?(@.paymentId == " + p2.getPaymentId() + ")]").doesNotExist());

        // Admin filter by refundStatus=NONE -> only p2 returned
        mockMvc.perform(get("/api/admin/payments")
                        .with(auth(admin))
                        .param("refundStatus", "NONE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.paymentId == " + p2.getPaymentId() + ")]").exists())
                .andExpect(jsonPath("$.content[?(@.paymentId == " + p1.getPaymentId() + ")]").doesNotExist());

        // Admin filter by invalid refundStatus (e.g. IN_PROGRESS) -> 400 Bad Request
        mockMvc.perform(get("/api/admin/payments")
                        .with(auth(admin))
                        .param("refundStatus", "IN_PROGRESS"))
                .andExpect(status().isBadRequest());
    }
}
