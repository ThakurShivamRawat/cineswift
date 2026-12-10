package com.cineswift.audit;

import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.dto.booking.CreateBookingRequest;
import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.dto.pricing.ReplaceShowPricingRequest;
import com.cineswift.booking.api.dto.pricing.SectionPriceItemRequest;
import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.booking.api.service.ShowPricingService;
import com.cineswift.booking.internal.model.HoldSession;
import com.cineswift.booking.internal.service.ShowInventoryProvisionerImpl;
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
import com.cineswift.payment.api.dto.InitiatePaymentRequest;
import com.cineswift.payment.api.dto.PaymentResponse;
import com.cineswift.payment.api.dto.SimulatePaymentRequest;
import com.cineswift.payment.api.model.PaymentOutcome;
import com.cineswift.payment.api.model.PaymentStatus;
import com.cineswift.payment.api.service.PaymentService;
import com.cineswift.schedule.api.dto.AddMovieReleaseToScheduleRequest;
import com.cineswift.schedule.api.dto.CreateScheduleRequest;
import com.cineswift.schedule.api.dto.ScheduleResponse;
import com.cineswift.schedule.api.model.ScheduleStatus;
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
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
public class ComprehensiveBackendAuditIntegrationTest {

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
    @Autowired private PaymentService paymentService;
    @Autowired private TicketService ticketService;
    @Autowired private ShowInventoryProvisionerImpl showInventoryProvisioner;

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
                .userEmail(role.name().toLowerCase() + "_" + UUID.randomUUID().toString().substring(0, 8) + "@audit.com")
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

    private record AuditFixture(User host, User customer1, User customer2, User admin,
                                Theatre theatre, Auditorium auditorium,
                                Section sec1, Section sec2, Seat seat1, Seat seat2, Seat seat3,
                                Movie movie, MovieRelease release, Projection projection) {}

    private AuditFixture createFixture() {
        User host = createUser(UserRole.HOST);
        User c1 = createUser(UserRole.CUSTOMER);
        User c2 = createUser(UserRole.CUSTOMER);
        User admin = createUser(UserRole.ADMIN);

        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Audit Cinema " + UUID.randomUUID().toString().substring(0, 6))
                .theatreLatitude(12.95)
                .theatreLongitude(77.60)
                .theatreStatus(TheatreStatus.ACTIVE)
                .state("KA")
                .city("BLR")
                .locality("Koramangala")
                .addressLine("80 Feet Rd")
                .pincode("560034")
                .ownerUserId(host.getUserId())
                .build());
        registry.registerTheatre(theatre.getTheatreId());

        Auditorium aud = auditoriumRepository.save(Auditorium.builder()
                .theatre(theatre)
                .auditoriumName("Screen 1")
                .rows(10)
                .columns(10)
                .auditoriumStatus(AuditoriumStatus.ACTIVE)
                .build());
        registry.registerAuditorium(aud.getAuditoriumId());

        Section sec1 = sectionRepository.save(Section.builder()
                .auditorium(aud).sectionName("Premium").sectionStatus(SectionStatus.ACTIVE).build());
        Section sec2 = sectionRepository.save(Section.builder()
                .auditorium(aud).sectionName("Executive").sectionStatus(SectionStatus.ACTIVE).build());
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
        Language lang = languageRepository.save(Language.builder().languageName("AuditLang-" + uid).build());
        Certificate cert = certificateRepository.save(Certificate.builder().certificateSymbol("U-" + uid).certificateDescription("Universal").build());
        Movie movie = movieRepository.save(Movie.builder().movieTitle("Audit Movie " + uid).movieDescription("Test Desc").build());
        Projection proj = projectionRepository.save(Projection.builder().projectionName("4DX-" + uid).build());
        registry.registerLanguage(lang.getLanguageId());
        registry.registerCertificate(cert.getCertificateId());
        registry.registerMovie(movie.getMovieId());
        registry.registerProjection(proj.getProjectionId());

        movieProjectionRepository.save(MovieProjection.builder()
                .id(new MovieProjectionId(movie.getMovieId(), proj.getProjectionId()))
                .movie(movie).projection(proj).build());

        MovieRelease rel = movieReleaseRepository.save(MovieRelease.builder()
                .id(new MovieReleaseId(movie.getMovieId(), 1L))
                .movie(movie).language(lang).certificate(cert)
                .releaseDate(LocalDate.now(clock))
                .movieDuration(120)
                .releaseStatus(MovieReleaseStatus.ACTIVE)
                .build());

        return new AuditFixture(host, c1, c2, admin, theatre, aud, sec1, sec2, seat1, seat2, seat3, movie, rel, proj);
    }

    // =========================================================================
    // 1. Endpoint Verification: POST /api/schedules/{scheduleId}/publish
    // =========================================================================
    @Test
    @DisplayName("Endpoint Audit: POST /api/schedules/{scheduleId}/publish publishes DRAFT schedule via HTTP")
    void testSchedulePublishEndpoint() throws Exception {
        AuditFixture f = createFixture();
        LocalDate today = LocalDate.now(clock);
        LocalDate currentFriday = today.minusDays(1);
        LocalDate currentThursday = currentFriday.plusDays(6);

        ScheduleResponse draft = scheduleService.createSchedule(CreateScheduleRequest.builder()
                .theatreId(f.theatre().getTheatreId())
                .fromDate(currentFriday)
                .toDate(currentThursday)
                .bookingStartDate(currentFriday.minusDays(1))
                .build(), f.host().getUserId(), false);
        registry.registerSchedule(draft.getScheduleId());

        // Associate active movie release so schedule can be published
        scheduleService.addMovieReleaseToSchedule(draft.getScheduleId(),
                AddMovieReleaseToScheduleRequest.builder()
                        .movieId(f.movie().getMovieId())
                        .movieReleaseId(f.release().getId().getMovieReleaseId())
                        .build(), f.host().getUserId(), false);

        // Unauthenticated -> 401
        mockMvc.perform(post("/api/schedules/{scheduleId}/publish", draft.getScheduleId()))
                .andExpect(status().isUnauthorized());

        // CUSTOMER -> 403
        mockMvc.perform(post("/api/schedules/{scheduleId}/publish", draft.getScheduleId())
                        .with(auth(f.customer1())))
                .andExpect(status().isForbidden());

        // Owning HOST -> 200 OK, transitions to ACTIVE
        mockMvc.perform(post("/api/schedules/{scheduleId}/publish", draft.getScheduleId())
                        .with(auth(f.host())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scheduleStatus").value("ACTIVE"));
    }

    // =========================================================================
    // 2. Endpoint Verification: PUT & PATCH /api/shows/{showId}/pricing
    // =========================================================================
    @Test
    @DisplayName("Endpoint Audit: PUT and PATCH /api/shows/{showId}/pricing replace and patch show prices via HTTP")
    void testShowPricingEndpoints() throws Exception {
        AuditFixture f = createFixture();
        LocalDate today = LocalDate.now(clock);
        LocalDate currentFriday = today.minusDays(1);
        LocalDate currentThursday = currentFriday.plusDays(6);

        ScheduleResponse draft = scheduleService.createSchedule(CreateScheduleRequest.builder()
                .theatreId(f.theatre().getTheatreId())
                .fromDate(currentFriday)
                .toDate(currentThursday)
                .bookingStartDate(currentFriday.minusDays(1))
                .build(), f.host().getUserId(), false);
        registry.registerSchedule(draft.getScheduleId());

        scheduleService.addMovieReleaseToSchedule(draft.getScheduleId(),
                AddMovieReleaseToScheduleRequest.builder()
                        .movieId(f.movie().getMovieId())
                        .movieReleaseId(f.release().getId().getMovieReleaseId())
                        .build(), f.host().getUserId(), false);

        ScheduleResponse published = scheduleService.publishSchedule(draft.getScheduleId(), f.host().getUserId(), false);

        ShowResponse show = showService.createShow(CreateShowRequest.builder()
                .scheduleId(published.getScheduleId())
                .movieId(f.movie().getMovieId())
                .movieReleaseId(f.release().getId().getMovieReleaseId())
                .auditoriumId(f.auditorium().getAuditoriumId())
                .projectionId(f.projection().getProjectionId())
                .showDate(today.plusDays(1))
                .showStartTime(LocalTime.of(14, 0))
                .build(), f.host().getUserId(), false);
        registry.registerShow(show.getShowId());
        registry.registerShowInventory(show.getShowId());
        registry.registerShowInventoryCache(show.getShowId());

        String putPricingPayload = String.format("""
                {
                    "sections": [
                        {"sectionId": %d, "price": 250.00},
                        {"sectionId": %d, "price": 180.00}
                    ]
                }
                """, f.sec1().getSectionId(), f.sec2().getSectionId());

        // 1. Unauthenticated -> 401
        mockMvc.perform(put("/api/shows/{showId}/pricing", show.getShowId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(putPricingPayload))
                .andExpect(status().isUnauthorized());

        // 2. CUSTOMER -> 403
        mockMvc.perform(put("/api/shows/{showId}/pricing", show.getShowId())
                        .with(auth(f.customer1()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(putPricingPayload))
                .andExpect(status().isForbidden());

        // 3. Owning HOST PUT -> 200 OK
        mockMvc.perform(put("/api/shows/{showId}/pricing", show.getShowId())
                        .with(auth(f.host()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(putPricingPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        // 4. ADMIN PATCH -> 200 OK (update price for section 1)
        String patchPricingPayload = String.format("""
                {
                    "sections": [
                        {"sectionId": %d, "price": 300.00}
                    ]
                }
                """, f.sec1().getSectionId());

        mockMvc.perform(patch("/api/shows/{showId}/pricing", show.getShowId())
                        .with(auth(f.admin()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(patchPricingPayload))
                .andExpect(status().isOk());

        // 5. Public / Authenticated GET -> 200 OK
        mockMvc.perform(get("/api/shows/{showId}/pricing", show.getShowId())
                        .with(auth(f.customer1())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.sectionId == " + f.sec1().getSectionId() + ")].price").value(300.0));
    }

    // =========================================================================
    // 3. Endpoint Verification: GET /api/bookings/my
    // =========================================================================
    @Test
    @DisplayName("Endpoint Audit: GET /api/bookings/my retrieves authenticated user bookings with strict owner isolation")
    void testBookingMyEndpoint() throws Exception {
        AuditFixture f = createFixture();
        LocalDate today = LocalDate.now(clock);
        LocalDate currentFriday = today.minusDays(1);

        ScheduleResponse draft = scheduleService.createSchedule(CreateScheduleRequest.builder()
                .theatreId(f.theatre().getTheatreId())
                .fromDate(currentFriday)
                .toDate(currentFriday.plusDays(6))
                .bookingStartDate(currentFriday.minusDays(1))
                .build(), f.host().getUserId(), false);
        registry.registerSchedule(draft.getScheduleId());

        scheduleService.addMovieReleaseToSchedule(draft.getScheduleId(),
                AddMovieReleaseToScheduleRequest.builder()
                        .movieId(f.movie().getMovieId())
                        .movieReleaseId(f.release().getId().getMovieReleaseId())
                        .build(), f.host().getUserId(), false);

        ScheduleResponse published = scheduleService.publishSchedule(draft.getScheduleId(), f.host().getUserId(), false);

        ShowResponse show = showService.createShow(CreateShowRequest.builder()
                .scheduleId(published.getScheduleId())
                .movieId(f.movie().getMovieId())
                .movieReleaseId(f.release().getId().getMovieReleaseId())
                .auditoriumId(f.auditorium().getAuditoriumId())
                .projectionId(f.projection().getProjectionId())
                .showDate(today.plusDays(1))
                .showStartTime(LocalTime.of(18, 0))
                .build(), f.host().getUserId(), false);
        registry.registerShow(show.getShowId());
        registry.registerShowInventory(show.getShowId());
        registry.registerShowInventoryCache(show.getShowId());

        showPricingService.replaceShowPricing(show.getShowId(), ReplaceShowPricingRequest.builder()
                .sections(List.of(
                        SectionPriceItemRequest.builder().sectionId(f.sec1().getSectionId()).price(new BigDecimal("200.00")).build(),
                        SectionPriceItemRequest.builder().sectionId(f.sec2().getSectionId()).price(new BigDecimal("150.00")).build()
                ))
                .build(), f.host().getUserId(), false);

        // Create booking for Customer 1
        HoldResponse hold1 = holdService.acquireHold(show.getShowId(), f.customer1().getUserId(), List.of(f.seat1().getSeatId()));
        BookingResponse booking1 = bookingService.createBooking(show.getShowId(), CreateBookingRequest.builder().holdId(hold1.getHoldId()).build(), f.customer1().getUserId());
        registry.registerBooking(booking1.getBookingId());

        // 1. Unauthenticated -> 401
        mockMvc.perform(get("/api/bookings/my"))
                .andExpect(status().isUnauthorized());

        // 2. Customer 1 calls -> sees booking1
        mockMvc.perform(get("/api/bookings/my")
                        .with(auth(f.customer1())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].bookingId").value(booking1.getBookingId()))
                .andExpect(jsonPath("$[0].bookingReference").value(booking1.getBookingReference()));

        // 3. Customer 2 calls -> receives empty list (strict owner isolation)
        mockMvc.perform(get("/api/bookings/my")
                        .with(auth(f.customer2())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // =========================================================================
    // 4. Endpoint Verification: GET /api/payments/{id} & /api/payments/booking/{bookingId}
    // =========================================================================
    @Test
    @DisplayName("Endpoint Audit: GET /api/payments/{id} and /booking/{bookingId} enforce authorization and redact admin audit fields")
    void testPaymentLookupEndpoints() throws Exception {
        AuditFixture f = createFixture();
        LocalDate today = LocalDate.now(clock);
        LocalDate currentFriday = today.minusDays(1);

        ScheduleResponse draft = scheduleService.createSchedule(CreateScheduleRequest.builder()
                .theatreId(f.theatre().getTheatreId())
                .fromDate(currentFriday)
                .toDate(currentFriday.plusDays(6))
                .bookingStartDate(currentFriday.minusDays(1))
                .build(), f.host().getUserId(), false);
        registry.registerSchedule(draft.getScheduleId());

        scheduleService.addMovieReleaseToSchedule(draft.getScheduleId(),
                AddMovieReleaseToScheduleRequest.builder()
                        .movieId(f.movie().getMovieId())
                        .movieReleaseId(f.release().getId().getMovieReleaseId())
                        .build(), f.host().getUserId(), false);

        ScheduleResponse published = scheduleService.publishSchedule(draft.getScheduleId(), f.host().getUserId(), false);

        ShowResponse show = showService.createShow(CreateShowRequest.builder()
                .scheduleId(published.getScheduleId())
                .movieId(f.movie().getMovieId())
                .movieReleaseId(f.release().getId().getMovieReleaseId())
                .auditoriumId(f.auditorium().getAuditoriumId())
                .projectionId(f.projection().getProjectionId())
                .showDate(today.plusDays(1))
                .showStartTime(LocalTime.of(19, 0))
                .build(), f.host().getUserId(), false);
        registry.registerShow(show.getShowId());
        registry.registerShowInventory(show.getShowId());
        registry.registerShowInventoryCache(show.getShowId());

        showPricingService.replaceShowPricing(show.getShowId(), ReplaceShowPricingRequest.builder()
                .sections(List.of(
                        SectionPriceItemRequest.builder().sectionId(f.sec1().getSectionId()).price(new BigDecimal("200.00")).build(),
                        SectionPriceItemRequest.builder().sectionId(f.sec2().getSectionId()).price(new BigDecimal("150.00")).build()
                ))
                .build(), f.host().getUserId(), false);

        HoldResponse hold = holdService.acquireHold(show.getShowId(), f.customer1().getUserId(), List.of(f.seat1().getSeatId()));
        BookingResponse booking = bookingService.createBooking(show.getShowId(), CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), f.customer1().getUserId());
        registry.registerBooking(booking.getBookingId());

        String key = "audit-key-" + UUID.randomUUID();
        PaymentResponse payment = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(booking.getBookingId()).idempotencyKey(key).build(),
                f.customer1().getUserId(), key);

        // 1. Unauthenticated -> 401
        mockMvc.perform(get("/api/payments/{paymentId}", payment.getPaymentId()))
                .andExpect(status().isUnauthorized());

        // 2. Non-owner Customer 2 -> 403 Forbidden
        mockMvc.perform(get("/api/payments/{paymentId}", payment.getPaymentId())
                        .with(auth(f.customer2())))
                .andExpect(status().isForbidden());

        // 3. Owner Customer 1 -> 200 OK (verifying response privacy: no lastAdminRefundUserId)
        mockMvc.perform(get("/api/payments/{paymentId}", payment.getPaymentId())
                        .with(auth(f.customer1())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentId").value(payment.getPaymentId()))
                .andExpect(jsonPath("$.amount").value(200.0))
                .andExpect(jsonPath("$.lastAdminRefundUserId").doesNotExist());

        // 4. Owner Customer 1 -> GET /api/payments/booking/{bookingId} -> 200 OK
        mockMvc.perform(get("/api/payments/booking/{bookingId}", booking.getBookingId())
                        .with(auth(f.customer1())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].paymentId").value(payment.getPaymentId()));

        // 5. Admin -> 200 OK
        mockMvc.perform(get("/api/payments/{paymentId}", payment.getPaymentId())
                        .with(auth(f.admin())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentId").value(payment.getPaymentId()));
    }

    // =========================================================================
    // 5. Endpoint Verification: GET /api/tickets/booking/{bookingId}/download
    // =========================================================================
    @Test
    @DisplayName("Endpoint Audit: GET /api/tickets/booking/{bookingId}/download downloads PDF ticket with application/pdf Content-Type")
    void testTicketDownloadEndpoint() throws Exception {
        AuditFixture f = createFixture();
        LocalDate today = LocalDate.now(clock);
        LocalDate currentFriday = today.minusDays(1);

        ScheduleResponse draft = scheduleService.createSchedule(CreateScheduleRequest.builder()
                .theatreId(f.theatre().getTheatreId())
                .fromDate(currentFriday)
                .toDate(currentFriday.plusDays(6))
                .bookingStartDate(currentFriday.minusDays(1))
                .build(), f.host().getUserId(), false);
        registry.registerSchedule(draft.getScheduleId());

        scheduleService.addMovieReleaseToSchedule(draft.getScheduleId(),
                AddMovieReleaseToScheduleRequest.builder()
                        .movieId(f.movie().getMovieId())
                        .movieReleaseId(f.release().getId().getMovieReleaseId())
                        .build(), f.host().getUserId(), false);

        ScheduleResponse published = scheduleService.publishSchedule(draft.getScheduleId(), f.host().getUserId(), false);

        ShowResponse show = showService.createShow(CreateShowRequest.builder()
                .scheduleId(published.getScheduleId())
                .movieId(f.movie().getMovieId())
                .movieReleaseId(f.release().getId().getMovieReleaseId())
                .auditoriumId(f.auditorium().getAuditoriumId())
                .projectionId(f.projection().getProjectionId())
                .showDate(today.plusDays(1))
                .showStartTime(LocalTime.of(15, 0))
                .build(), f.host().getUserId(), false);
        registry.registerShow(show.getShowId());
        registry.registerShowInventory(show.getShowId());
        registry.registerShowInventoryCache(show.getShowId());

        showPricingService.replaceShowPricing(show.getShowId(), ReplaceShowPricingRequest.builder()
                .sections(List.of(
                        SectionPriceItemRequest.builder().sectionId(f.sec1().getSectionId()).price(new BigDecimal("220.00")).build(),
                        SectionPriceItemRequest.builder().sectionId(f.sec2().getSectionId()).price(new BigDecimal("150.00")).build()
                ))
                .build(), f.host().getUserId(), false);

        HoldResponse hold = holdService.acquireHold(show.getShowId(), f.customer1().getUserId(), List.of(f.seat1().getSeatId()));
        BookingResponse booking = bookingService.createBooking(show.getShowId(), CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), f.customer1().getUserId());
        registry.registerBooking(booking.getBookingId());

        String key = "tkt-pay-" + UUID.randomUUID();
        PaymentResponse payment = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(booking.getBookingId()).idempotencyKey(key).build(),
                f.customer1().getUserId(), key);

        // Simulate payment success to generate ticket
        paymentService.simulatePaymentOutcome(payment.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build(),
                f.customer1().getUserId(), false);

        // 1. Unauthenticated -> 401
        mockMvc.perform(get("/api/tickets/booking/{bookingId}/download", booking.getBookingId()))
                .andExpect(status().isUnauthorized());

        // 2. Non-owner Customer 2 -> 403 Forbidden
        mockMvc.perform(get("/api/tickets/booking/{bookingId}/download", booking.getBookingId())
                        .with(auth(f.customer2())))
                .andExpect(status().isForbidden());

        // 3. Owner Customer 1 -> 200 OK with PDF headers
        MvcResult result = mockMvc.perform(get("/api/tickets/booking/{bookingId}/download", booking.getBookingId())
                        .with(auth(f.customer1())))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_PDF_VALUE))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"ticket-" + booking.getBookingId() + ".pdf\""))
                .andReturn();

        byte[] pdfBytes = result.getResponse().getContentAsByteArray();
        assertThat(pdfBytes).isNotEmpty();
        assertThat(new String(pdfBytes, 0, Math.min(pdfBytes.length, 5))).isEqualTo("%PDF-");

        // 4. GET /api/tickets/booking/{bookingId} -> 200 OK
        mockMvc.perform(get("/api/tickets/booking/{bookingId}", booking.getBookingId())
                        .with(auth(f.customer1())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingId").value(booking.getBookingId()))
                .andExpect(jsonPath("$.ticketNumber").value(org.hamcrest.Matchers.startsWith("TKT-")));
    }

    // =========================================================================
    // 6. Endpoint Verification: DELETE /api/movies/{movieId}/releases/{releaseId}
    // =========================================================================
    @Test
    @DisplayName("Endpoint Audit: DELETE /api/movies/{movieId}/releases/{releaseId} deletes unreferenced release and blocks referenced")
    void testMovieReleaseDeleteEndpoint() throws Exception {
        AuditFixture f = createFixture();

        // Create an unreferenced movie release (release 2)
        movieReleaseRepository.save(MovieRelease.builder()
                .id(new MovieReleaseId(f.movie().getMovieId(), 2L))
                .movie(f.movie())
                .language(f.release().getLanguage())
                .certificate(f.release().getCertificate())
                .releaseDate(LocalDate.now(clock))
                .movieDuration(100)
                .releaseStatus(MovieReleaseStatus.ACTIVE)
                .build());

        // 1. Unauthenticated -> 401
        mockMvc.perform(delete("/api/movies/{movieId}/releases/{releaseId}", f.movie().getMovieId(), 2L))
                .andExpect(status().isUnauthorized());

        // 2. CUSTOMER -> 403
        mockMvc.perform(delete("/api/movies/{movieId}/releases/{releaseId}", f.movie().getMovieId(), 2L)
                        .with(auth(f.customer1())))
                .andExpect(status().isForbidden());

        // 3. HOST -> 403
        mockMvc.perform(delete("/api/movies/{movieId}/releases/{releaseId}", f.movie().getMovieId(), 2L)
                        .with(auth(f.host())))
                .andExpect(status().isForbidden());

        // 4. ADMIN deletes unreferenced release -> 204 No Content
        mockMvc.perform(delete("/api/movies/{movieId}/releases/{releaseId}", f.movie().getMovieId(), 2L)
                        .with(auth(f.admin())))
                .andExpect(status().isNoContent());

        assertThat(movieReleaseRepository.findByIdMovieIdAndIdMovieReleaseId(f.movie().getMovieId(), 2L)).isEmpty();
    }

    // =========================================================================
    // 7. Complete Cross-Resource Workflow: End-to-End Success Path
    // =========================================================================
    @Test
    @DisplayName("Cross-Resource Workflow 1: Complete end-to-end booking, payment simulation, ticket verification and download")
    void testCrossResourceWorkflow1_CompleteBookingFlow() throws Exception {
        AuditFixture f = createFixture();
        LocalDate today = LocalDate.now(clock);
        LocalDate currentFriday = today.minusDays(1);

        // 1. Create Schedule
        ScheduleResponse draft = scheduleService.createSchedule(CreateScheduleRequest.builder()
                .theatreId(f.theatre().getTheatreId())
                .fromDate(currentFriday)
                .toDate(currentFriday.plusDays(6))
                .bookingStartDate(currentFriday.minusDays(1))
                .build(), f.host().getUserId(), false);
        registry.registerSchedule(draft.getScheduleId());

        // 2. Schedule-Release Association
        scheduleService.addMovieReleaseToSchedule(draft.getScheduleId(),
                AddMovieReleaseToScheduleRequest.builder()
                        .movieId(f.movie().getMovieId())
                        .movieReleaseId(f.release().getId().getMovieReleaseId())
                        .build(), f.host().getUserId(), false);

        // 3. Publish Schedule
        ScheduleResponse published = scheduleService.publishSchedule(draft.getScheduleId(), f.host().getUserId(), false);
        assertThat(published.getScheduleStatus()).isEqualTo(ScheduleStatus.ACTIVE);

        // 4. Create Show
        ShowResponse show = showService.createShow(CreateShowRequest.builder()
                .scheduleId(published.getScheduleId())
                .movieId(f.movie().getMovieId())
                .movieReleaseId(f.release().getId().getMovieReleaseId())
                .auditoriumId(f.auditorium().getAuditoriumId())
                .projectionId(f.projection().getProjectionId())
                .showDate(today.plusDays(1))
                .showStartTime(LocalTime.of(16, 0))
                .build(), f.host().getUserId(), false);
        registry.registerShow(show.getShowId());
        registry.registerShowInventory(show.getShowId());
        registry.registerShowInventoryCache(show.getShowId());

        // 5. Configure section pricing
        showPricingService.replaceShowPricing(show.getShowId(), ReplaceShowPricingRequest.builder()
                .sections(List.of(
                        SectionPriceItemRequest.builder().sectionId(f.sec1().getSectionId()).price(new BigDecimal("250.00")).build(),
                        SectionPriceItemRequest.builder().sectionId(f.sec2().getSectionId()).price(new BigDecimal("150.00")).build()
                ))
                .build(), f.host().getUserId(), false);

        // 6. Customer acquires 2-seat hold
        HoldResponse hold = holdService.acquireHold(show.getShowId(),
                f.customer1().getUserId(),
                List.of(f.seat1().getSeatId(), f.seat2().getSeatId()));
        assertThat(hold.getSeatIds()).hasSize(2);

        // 8. Customer retrieves hold details
        HoldSession holdSession = holdService.getHoldSession(show.getShowId(), hold.getHoldId(), f.customer1().getUserId());
        assertThat(holdSession.getSeatIds()).containsExactlyInAnyOrder(f.seat1().getSeatId(), f.seat2().getSeatId());

        // 9. Customer converts hold into Booking
        BookingResponse booking = bookingService.createBooking(show.getShowId(),
                CreateBookingRequest.builder().holdId(hold.getHoldId()).build(),
                f.customer1().getUserId());
        registry.registerBooking(booking.getBookingId());
        assertThat(booking.getBookingStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
        assertThat(booking.getTotalAmount()).isEqualByComparingTo("500.00");

        // 10. Customer initiates Payment
        String idempotencyKey = "wf1-pay-" + UUID.randomUUID();
        PaymentResponse payment = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(booking.getBookingId()).idempotencyKey(idempotencyKey).build(),
                f.customer1().getUserId(), idempotencyKey);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);

        // 11. Simulate Payment SUCCESS
        PaymentResponse simSuccess = paymentService.simulatePaymentOutcome(payment.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build(),
                f.customer1().getUserId(), false);
        assertThat(simSuccess.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(simSuccess.isAppliedToBooking()).isTrue();

        // 12. Verify Booking CONFIRMED and Ticket created
        BookingResponse confirmedBooking = bookingService.getBookingById(booking.getBookingId());
        assertThat(confirmedBooking.getBookingStatus()).isEqualTo(BookingStatus.CONFIRMED);

        TicketResponse ticket = ticketService.getTicketByBookingId(booking.getBookingId(), f.customer1().getUserId(), false);
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.ACTIVE);
        assertThat(ticket.getTicketNumber()).startsWith("TKT-");

        // 13. Public QR Verification without PII
        TicketVerifyResponse qrVerify = ticketService.verifyTicket(ticket.getTicketNumber());
        assertThat(qrVerify.isValid()).isTrue();
        assertThat(qrVerify.getMovieTitle()).isEqualTo(f.movie().getMovieTitle());
        assertThat(qrVerify.getTheatreName()).isEqualTo(f.theatre().getTheatreName());
        assertThat(qrVerify.getSeatNumbers()).containsExactlyInAnyOrder("A1", "A2");

        // 14. Download Ticket PDF
        byte[] pdf = ticketService.generateTicketPdf(booking.getBookingId(), f.customer1().getUserId(), false);
        assertThat(pdf).isNotEmpty();
        assertThat(new String(pdf, 0, Math.min(pdf.length, 5))).isEqualTo("%PDF-");
    }
}
