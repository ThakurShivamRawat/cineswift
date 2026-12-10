package com.cineswift.show;

import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.dto.booking.CreateBookingRequest;
import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
import com.cineswift.booking.internal.guard.BookingShowModificationGuard;
import com.cineswift.booking.internal.repository.ShowSectionPriceRepository;
import com.cineswift.booking.internal.service.ShowInventoryProvisionerImpl;
import com.cineswift.payment.api.dto.InitiatePaymentRequest;
import com.cineswift.payment.api.dto.PaymentResponse;
import com.cineswift.payment.api.dto.SimulatePaymentRequest;
import com.cineswift.payment.api.model.PaymentOutcome;
import com.cineswift.payment.api.model.PaymentStatus;
import com.cineswift.payment.api.model.RefundStatus;
import com.cineswift.payment.api.service.PaymentService;
import com.cineswift.payment.internal.entity.Payment;
import com.cineswift.payment.internal.repository.PaymentRepository;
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
import com.cineswift.show.api.dto.CancelShowRequest;
import com.cineswift.show.api.dto.ShowResponse;
import com.cineswift.show.api.model.ShowStatus;
import com.cineswift.show.internal.model.Show;
import com.cineswift.show.internal.repository.ShowRepository;
import com.cineswift.test.util.TestFixtureRegistry;
import com.cineswift.theatre.api.model.AuditoriumStatus;
import com.cineswift.theatre.api.model.TheatreStatus;
import com.cineswift.theatre.api.service.AuditoriumService;
import com.cineswift.theatre.api.service.TheatreService;
import com.cineswift.theatre.internal.model.Auditorium;
import com.cineswift.theatre.internal.model.Theatre;
import com.cineswift.theatre.internal.repository.AuditoriumRepository;
import com.cineswift.theatre.internal.repository.TheatreRepository;
import com.cineswift.ticket.api.dto.TicketResponse;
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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ShowCancellationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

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
    private ShowSectionPriceRepository showSectionPriceRepository;

    @Autowired
    private ShowInventoryProvisionerImpl showInventoryProvisioner;

    @Autowired
    private HoldService holdService;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private TicketService ticketService;

    @Autowired
    private AuditoriumService auditoriumService;

    @Autowired
    private TheatreService theatreService;

    @MockitoSpyBean
    private BookingShowModificationGuard bookingShowModificationGuard;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private Clock clock;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;
    private User hostUser;
    private User customerUser;
    private Theatre theatre;
    private Auditorium auditorium;
    private Show show;
    private Long seatId;

    private RequestPostProcessor hostAuth(Long userId) {
        return jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_HOST"))
                .jwt(j -> j.subject(userId.toString()).claim("role", "HOST"));
    }

    private RequestPostProcessor customerAuth(Long userId) {
        return jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                .jwt(j -> j.subject(userId.toString()).claim("role", "CUSTOMER"));
    }

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();
        String uid = UUID.randomUUID().toString().substring(0, 8);

        hostUser = userRepository.save(User.builder()
                .userFullName("Cancel Host " + uid)
                .userEmail("cancel_h_" + uid + "@test.com")
                .userDob(LocalDate.of(1990, 1, 1))
                .passwordHash("hash")
                .userRole(UserRole.HOST)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(hostUser.getUserId());

        customerUser = userRepository.save(User.builder()
                .userFullName("Cancel Cust " + uid)
                .userEmail("cancel_c_" + uid + "@test.com")
                .userDob(LocalDate.of(1995, 5, 20))
                .passwordHash("hash")
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(customerUser.getUserId());

        theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Cancel Cine " + uid)
                .theatreStatus(TheatreStatus.ACTIVE)
                .city("BLR")
                .state("KA")
                .locality("Loc")
                .addressLine("Line")
                .pincode("560001")
                .theatreLatitude(12.9)
                .theatreLongitude(77.6)
                .ownerUserId(hostUser.getUserId())
                .build());
        registry.registerTheatre(theatre.getTheatreId());

        auditorium = auditoriumRepository.save(Auditorium.builder()
                .theatre(theatre)
                .auditoriumName("Audi " + uid)
                .rows(10)
                .columns(10)
                .build());
        registry.registerAuditorium(auditorium.getAuditoriumId());

        Long sectionId = jdbcTemplate.queryForObject(
                "INSERT INTO sections (auditorium_id, section_name, created_at, updated_at) VALUES (?, 'Balcony', NOW(), NOW()) RETURNING section_id",
                Long.class, auditorium.getAuditoriumId());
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

        Projection projection = projectionRepository.save(Projection.builder().projectionName("Proj " + uid).build());
        registry.registerProjection(projection.getProjectionId());

        movieProjectionRepository.save(MovieProjection.builder()
                .id(new MovieProjectionId(movie.getMovieId(), projection.getProjectionId()))
                .movie(movie)
                .projection(projection)
                .build());
        registry.registerMovieProjection(movie.getMovieId(), projection.getProjectionId());

        MovieRelease movieRelease = movieReleaseRepository.save(MovieRelease.builder()
                .id(new MovieReleaseId(movie.getMovieId(), 1L))
                .movie(movie)
                .language(language)
                .certificate(certificate)
                .movieDuration(120)
                .releaseDate(LocalDate.of(2026, 9, 1))
                .build());
        registry.registerMovieRelease(movie.getMovieId(), 1L);

        LocalDate today = LocalDate.now(clock);
        LocalDate friday = today.plusDays(5);
        LocalDate thursday = friday.plusDays(6);

        Schedule schedule = scheduleRepository.save(Schedule.builder()
                .theatreId(theatre.getTheatreId())
                .fromDate(friday)
                .toDate(thursday)
                .bookingStartDate(today.minusDays(1))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        registry.registerSchedule(schedule.getScheduleId());

        scheduleMovieReleaseRepository.save(ScheduleMovieRelease.builder()
                .id(new ScheduleMovieReleaseId(schedule.getScheduleId(), movie.getMovieId(), 1L))
                .schedule(schedule)
                .build());
        registry.registerScheduleMovieRelease(schedule.getScheduleId(), movie.getMovieId(), 1L);

        show = showRepository.save(Show.builder()
                .scheduleId(schedule.getScheduleId())
                .movieId(movie.getMovieId())
                .movieReleaseId(1L)
                .auditoriumId(auditorium.getAuditoriumId())
                .projectionId(projection.getProjectionId())
                .showDate(friday)
                .showStartTime(LocalTime.of(18, 0))
                .showStatus(ShowStatus.SCHEDULED)
                .build());
        registry.registerShow(show.getShowId());
        registry.registerShowInventoryCache(show.getShowId());

        showSectionPriceRepository.save(ShowSectionPrice.builder()
                .showId(show.getShowId())
                .sectionId(sectionId)
                .price(new BigDecimal("350.00"))
                .build());

        showInventoryProvisioner.provisionInventoryForShow(show.getShowId(), auditorium.getAuditoriumId());
    }

    @AfterEach
    void tearDown() {
        try {
            Mockito.reset(bookingShowModificationGuard);
        } finally {
            if (registry != null) {
                if (show != null) {
                    registry.registerShow(show.getShowId());
                }
                List<Long> allShowIds = new ArrayList<>(registry.getShowIds());
                allShowIds.forEach(registry::registerShowInventoryCache);
                if (!allShowIds.isEmpty()) {
                    String showIdList = String.join(",", allShowIds.stream().map(String::valueOf).toList());
                    registry.registerBookings(jdbcTemplate.queryForList(
                            "SELECT booking_id FROM bookings WHERE show_id IN (" + showIdList + ")",
                            Long.class
                    ));
                }
                List<Long> allBookingIds = new ArrayList<>(registry.getBookingIds());
                if (!allBookingIds.isEmpty()) {
                    String bookingIdList = String.join(",", allBookingIds.stream().map(String::valueOf).toList());
                    registry.registerPayments(jdbcTemplate.queryForList(
                            "SELECT payment_id FROM payments WHERE booking_id IN (" + bookingIdList + ")",
                            Long.class
                    ));
                    registry.registerTickets(jdbcTemplate.queryForList(
                            "SELECT ticket_id FROM tickets WHERE booking_id IN (" + bookingIdList + ")",
                            Long.class
                    ));
                }
                registry.cleanUp();
            }
        }
    }

    @Test
    @DisplayName("Task 6: Show cancellation requires non-blank cancellation reason (400 on empty/blank)")
    void testCancelShowRequiresNonBlankReason() throws Exception {
        // 1. Missing body
        mockMvc.perform(post("/api/shows/" + show.getShowId() + "/cancel")
                        .with(hostAuth(hostUser.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());

        // 2. Blank reason
        mockMvc.perform(post("/api/shows/" + show.getShowId() + "/cancel")
                        .with(hostAuth(hostUser.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cancellationReason\": \"   \"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Task 6: Show cancellation stores cancellationReason, returns in ShowResponse and BookingResponse, and is idempotent")
    void testCancelShowStoresReasonAndExposesInBookings() throws Exception {
        // Customer books a seat
        HoldResponse hold = holdService.acquireHold(show.getShowId(), customerUser.getUserId(), List.of(seatId));
        BookingResponse booking = bookingService.createBooking(show.getShowId(),
                CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customerUser.getUserId());
        registry.registerBooking(booking.getBookingId());
        assertThat(booking.getBookingStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);

        // Host cancels show with specific reason
        String cancelJson = "{\"cancellationReason\": \"Severe weather warning and power outage\"}";
        mockMvc.perform(post("/api/shows/" + show.getShowId() + "/cancel")
                        .with(hostAuth(hostUser.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cancelJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.showStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.cancellationReason").value("Severe weather warning and power outage"));

        // Verify persistent column in database
        String dbReason = jdbcTemplate.queryForObject(
                "SELECT cancellation_reason FROM shows WHERE show_id = ?", String.class, show.getShowId());
        assertThat(dbReason).isEqualTo("Severe weather warning and power outage");

        // Verify customer BookingResponse has authoritative show cancellation reason and statuses
        BookingResponse fetchedBooking = bookingService.getBooking(booking.getBookingId(), customerUser.getUserId(), false);
        assertThat(fetchedBooking.getBookingStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(fetchedBooking.getCancellationReason()).isEqualTo("Severe weather warning and power outage");
        assertThat(fetchedBooking.getShowStatus()).isEqualTo(ShowStatus.CANCELLED);
        assertThat(fetchedBooking.getPaymentStatus()).isNull();
        assertThat(fetchedBooking.getRefundStatus()).isEqualTo(com.cineswift.payment.api.model.RefundStatus.NONE);

        // Idempotency: Re-cancelling with a different reason preserves original reason and returns 200 OK
        mockMvc.perform(post("/api/shows/" + show.getShowId() + "/cancel")
                        .with(hostAuth(hostUser.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cancellationReason\": \"Different reason\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.showStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.cancellationReason").value("Severe weather warning and power outage"));
    }

    @Test
    @DisplayName("Task 6: Attempting to cancel a COMPLETED show fails with 409 Conflict")
    void testCancelCompletedShowFailsWithConflict() throws Exception {
        // Mark show COMPLETED directly in DB
        jdbcTemplate.update("UPDATE shows SET show_status = 'COMPLETED' WHERE show_id = ?", show.getShowId());

        mockMvc.perform(post("/api/shows/" + show.getShowId() + "/cancel")
                        .with(hostAuth(hostUser.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cancellationReason\": \"Show was already completed\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Section 2 & 4: Paid booking Show cancellation triggers refund, preserves BookingResponse across auditorium/theatre deactivation, and prevents duplicate cascade")
    void testPaidBookingShowCancellationPreservesInfoAfterParentDeactivationAndPreventsDuplicateCascade() throws Exception {
        // 1. Customer acquires hold, creates booking, initiates payment, and completes payment
        HoldResponse hold = holdService.acquireHold(show.getShowId(), customerUser.getUserId(), List.of(seatId));
        BookingResponse createdBooking = bookingService.createBooking(
                show.getShowId(),
                CreateBookingRequest.builder().holdId(hold.getHoldId()).build(),
                customerUser.getUserId());
        registry.registerBooking(createdBooking.getBookingId());

        PaymentResponse payment = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(createdBooking.getBookingId()).build(),
                customerUser.getUserId(),
                "KEY-PAID-CANC-" + UUID.randomUUID());
        registry.registerPayment(payment.getPaymentId());

        paymentService.simulatePaymentOutcome(
                payment.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build(),
                customerUser.getUserId());

        TicketResponse issuedTicket = ticketService.getTicketByBookingId(createdBooking.getBookingId(), customerUser.getUserId(), false);
        registry.registerTicket(issuedTicket.getTicketId());
        assertThat(issuedTicket.getStatus()).isEqualTo(TicketStatus.ACTIVE);

        // 2. Host cancels Show with specific reason
        String originalReason = "Projection bulb failure prior to screening";
        mockMvc.perform(post("/api/shows/" + show.getShowId() + "/cancel")
                        .with(hostAuth(hostUser.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cancellationReason\": \"" + originalReason + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.showStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.cancellationReason").value(originalReason));

        // Verify booking cancelled, ticket invalidated, payment SUCCEEDED, mock refund COMPLETED
        BookingResponse afterCancel = bookingService.getBooking(createdBooking.getBookingId(), customerUser.getUserId(), false);
        assertThat(afterCancel.getBookingStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(afterCancel.getShowStatus()).isEqualTo(ShowStatus.CANCELLED);
        assertThat(afterCancel.getCancellationReason()).isEqualTo(originalReason);
        assertThat(afterCancel.getPaymentStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(afterCancel.getRefundStatus()).isEqualTo(RefundStatus.COMPLETED);

        TicketResponse cancelledTicket = ticketService.getTicketByBookingId(createdBooking.getBookingId(), customerUser.getUserId(), false);
        assertThat(cancelledTicket.getStatus()).isEqualTo(TicketStatus.CANCELLED);

        // 3. Repeated cancellation with different reason preserves original reason and does NOT repeat cascade
        mockMvc.perform(post("/api/shows/" + show.getShowId() + "/cancel")
                        .with(hostAuth(hostUser.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cancellationReason\": \"Attempted overwrite reason\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.showStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.cancellationReason").value(originalReason));

        verify(bookingShowModificationGuard, times(1)).handleShowCancelled(show.getShowId());
        verify(bookingShowModificationGuard, times(1)).onShowCancelled(show.getShowId());

        // 4. Permitted deactivation of parent auditorium & theatre after Show is CANCELLED
        auditoriumService.deactivateAuditorium(auditorium.getAuditoriumId(), hostUser.getUserId(), false);
        theatreService.deactivateTheatre(theatre.getTheatreId(), hostUser.getUserId(), false);

        // Normal customer-facing Show endpoint must still hide Show under inactive theatre/auditorium (404)
        mockMvc.perform(get("/api/shows/" + show.getShowId())
                        .with(customerAuth(customerUser.getUserId())))
                .andExpect(status().isNotFound());

        // Customer booking endpoint must still retain authoritative Show status, cancellation reason, payment & refund statuses
        mockMvc.perform(get("/api/bookings/" + createdBooking.getBookingId())
                        .with(customerAuth(customerUser.getUserId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingId").value(createdBooking.getBookingId()))
                .andExpect(jsonPath("$.bookingStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.showStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.cancellationReason").value(originalReason))
                .andExpect(jsonPath("$.paymentStatus").value("SUCCEEDED"))
                .andExpect(jsonPath("$.refundStatus").value("COMPLETED"));
    }

    @Test
    @DisplayName("Section 4: Customer BookingResponse accurately exposes RefundStatus.REQUIRED and RefundStatus.FAILED on cancelled show")
    void testBookingResponseExposesRefundRequiredAndFailedOnCancelledShow() throws Exception {
        HoldResponse hold = holdService.acquireHold(show.getShowId(), customerUser.getUserId(), List.of(seatId));
        BookingResponse booking = bookingService.createBooking(
                show.getShowId(),
                CreateBookingRequest.builder().holdId(hold.getHoldId()).build(),
                customerUser.getUserId());
        registry.registerBooking(booking.getBookingId());

        String reason = "Technical failure in auditorium";
        mockMvc.perform(post("/api/shows/" + show.getShowId() + "/cancel")
                        .with(hostAuth(hostUser.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cancellationReason\": \"" + reason + "\"}"))
                .andExpect(status().isOk());

        Payment failedRefundPayment = paymentRepository.saveAndFlush(Payment.builder()
                .bookingId(booking.getBookingId())
                .userId(customerUser.getUserId())
                .amount(booking.getTotalAmount())
                .currency("INR")
                .idempotencyKey("KEY-RFD-FAIL-" + UUID.randomUUID())
                .status(PaymentStatus.SUCCEEDED)
                .appliedToBooking(true)
                .refundStatus(RefundStatus.FAILED)
                .build());
        registry.registerPayment(failedRefundPayment.getPaymentId());

        BookingResponse failedView = bookingService.getBooking(booking.getBookingId(), customerUser.getUserId(), false);
        assertThat(failedView.getShowStatus()).isEqualTo(ShowStatus.CANCELLED);
        assertThat(failedView.getCancellationReason()).isEqualTo(reason);
        assertThat(failedView.getPaymentStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(failedView.getRefundStatus()).isEqualTo(RefundStatus.FAILED);

        Payment requiredRefundPayment = paymentRepository.saveAndFlush(Payment.builder()
                .bookingId(booking.getBookingId())
                .userId(customerUser.getUserId())
                .amount(booking.getTotalAmount())
                .currency("INR")
                .idempotencyKey("KEY-RFD-REQ-" + UUID.randomUUID())
                .status(PaymentStatus.SUCCEEDED)
                .appliedToBooking(false)
                .refundStatus(RefundStatus.REQUIRED)
                .build());
        registry.registerPayment(requiredRefundPayment.getPaymentId());

        BookingResponse requiredView = bookingService.getBooking(booking.getBookingId(), customerUser.getUserId(), false);
        assertThat(requiredView.getPaymentStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(requiredView.getRefundStatus()).isEqualTo(RefundStatus.REQUIRED);
    }

    @Test
    @DisplayName("Historical BookingResponse retains showStatus=CANCELLED and authoritative reason after parent auditorium soft-deletion")
    void cancelledShowBookingRetainsAuthoritativeReasonAfterAuditoriumSoftDeletion() throws Exception {
        String reason = "Emergency auditorium projector fault";
        Long bookingId = createPaidBookingAndCancelShow(reason);

        auditoriumService.deleteAuditorium(auditorium.getAuditoriumId(), hostUser.getUserId(), false);

        assertThat(auditoriumRepository.findById(auditorium.getAuditoriumId()).orElseThrow().getAuditoriumStatus())
                .isEqualTo(AuditoriumStatus.DELETED);

        assertCustomerSeesHistoricalCancelledBookingWhileShowIsHidden(bookingId, reason);
    }

    @Test
    @DisplayName("Historical BookingResponse retains showStatus=CANCELLED and authoritative reason after parent theatre soft-deletion")
    void cancelledShowBookingRetainsAuthoritativeReasonAfterTheatreSoftDeletion() throws Exception {
        String reason = "Theatre structural inspection";
        Long bookingId = createPaidBookingAndCancelShow(reason);

        theatreService.deleteTheatre(theatre.getTheatreId(), hostUser.getUserId(), false);

        assertThat(theatreRepository.findById(theatre.getTheatreId()).orElseThrow().getTheatreStatus())
                .isEqualTo(TheatreStatus.DELETED);
        assertThat(auditoriumRepository.findById(auditorium.getAuditoriumId()).orElseThrow().getAuditoriumStatus())
                .isEqualTo(AuditoriumStatus.DELETED);

        assertCustomerSeesHistoricalCancelledBookingWhileShowIsHidden(bookingId, reason);
    }

    private RequestPostProcessor jwtForUser(User user, String role) {
        return jwt()
                .jwt(builder -> builder.subject(user.getUserId().toString()).claim("role", role))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private Long createPaidBookingAndCancelShow(String cancellationReason) throws Exception {
        HoldResponse hold = holdService.acquireHold(show.getShowId(), customerUser.getUserId(), List.of(seatId));
        BookingResponse booking = bookingService.createBooking(
                show.getShowId(),
                CreateBookingRequest.builder().holdId(hold.getHoldId()).build(),
                customerUser.getUserId()
        );
        registry.registerBooking(booking.getBookingId());

        PaymentResponse payment = paymentService.initiatePayment(
                InitiatePaymentRequest.builder()
                        .bookingId(booking.getBookingId())
                        .idempotencyKey("cancel-soft-delete-" + UUID.randomUUID())
                        .build(),
                customerUser.getUserId(),
                null
        );
        registry.registerPayment(payment.getPaymentId());

        paymentService.simulatePaymentOutcome(
                payment.getPaymentId(),
                SimulatePaymentRequest.builder()
                        .outcome(PaymentOutcome.SUCCESS)
                        .reason("Paid before show cancellation")
                        .build(),
                customerUser.getUserId(),
                false
        );

        mockMvc.perform(post("/api/shows/" + show.getShowId() + "/cancel")
                        .with(jwtForUser(hostUser, "HOST"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cancellationReason\":\"" + cancellationReason + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.showStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.cancellationReason").value(cancellationReason));

        return booking.getBookingId();
    }

    private void assertCustomerSeesHistoricalCancelledBookingWhileShowIsHidden(Long bookingId, String expectedReason) throws Exception {
        mockMvc.perform(get("/api/shows/" + show.getShowId())
                        .with(jwtForUser(customerUser, "CUSTOMER")))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/bookings/" + bookingId)
                        .with(jwtForUser(customerUser, "CUSTOMER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.showStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.cancellationReason").value(expectedReason))
                .andExpect(jsonPath("$.paymentStatus").value("SUCCEEDED"))
                .andExpect(jsonPath("$.refundStatus").value("COMPLETED"));

        BookingResponse bookingView = bookingService.getBooking(bookingId, customerUser.getUserId(), false);
        assertThat(bookingView.getBookingStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(bookingView.getShowStatus()).isEqualTo(ShowStatus.CANCELLED);
        assertThat(bookingView.getCancellationReason()).isEqualTo(expectedReason);
        assertThat(bookingView.getPaymentStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(bookingView.getRefundStatus()).isEqualTo(RefundStatus.COMPLETED);
    }
}
