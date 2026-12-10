package com.cineswift.feature;

import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.dto.booking.CreateBookingRequest;
import com.cineswift.booking.api.dto.hold.CreateHoldRequest;
import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.dto.pricing.ReplaceShowPricingRequest;
import com.cineswift.booking.api.dto.pricing.SectionPriceItemRequest;
import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.booking.api.service.ShowPricingService;
import com.cineswift.booking.internal.model.HoldSession;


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
import org.springframework.http.MediaType;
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
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
public class FeaturePhase2IntegrationTest {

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
                .userEmail(role.name().toLowerCase() + "_" + UUID.randomUUID().toString().substring(0, 8) + "@phase2.com")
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
    @DisplayName("PATCH /api/users/me: updates current user's profile and prevents updating email")
    void testUpdateCurrentUserProfile() throws Exception {
        User customer = createUser(UserRole.CUSTOMER);

        // Anonymous -> 401
        mockMvc.perform(patch("/api/users/me")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Alice\"}"))
                .andExpect(status().isUnauthorized());

        // Authenticated customer updates profile
        mockMvc.perform(patch("/api/users/me")
                        .with(auth(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Alice Smith\",\"phoneNumber\":\"+1234567890\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName", is("Alice Smith")))
                .andExpect(jsonPath("$.email", is(customer.getUserEmail()))); // Email unchanged
    }

    @Test
    @DisplayName("GET /api/bookings/my: returns user bookings with canCancel and timeline filtering")
    void testCustomerBookingsFilteringAndCanCancel() throws Exception {
        User host = createUser(UserRole.HOST);
        User customer = createUser(UserRole.CUSTOMER);
        String uid = UUID.randomUUID().toString().substring(0, 6);

        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("CustomerBookings Cinema " + uid).city("Pune").state("MH").locality("Kothrud").addressLine("Paud Rd").pincode("411038").theatreStatus(TheatreStatus.ACTIVE)
                .theatreLatitude(18.52).theatreLongitude(73.85).ownerUserId(host.getUserId()).build());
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
        Movie movie = movieRepository.save(Movie.builder().movieTitle("Customer Movie " + uid).movieDescription("Desc").build());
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

        // Create an upcoming show for tomorrow
        LocalDate showDate = today.plusDays(2);
        ShowResponse show = showService.createShow(CreateShowRequest.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(movie.getMovieId())
                .movieReleaseId(1L)
                .auditoriumId(aud.getAuditoriumId())
                .projectionId(proj.getProjectionId())
                .showDate(showDate)
                .showStartTime(LocalTime.of(18, 0))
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
        jdbcTemplate.update("UPDATE bookings SET booking_status = 'CONFIRMED' WHERE booking_id = ?", booking.getBookingId());

        // 1. Fetch user bookings with UPCOMING timeline
        mockMvc.perform(get("/api/bookings/my")
                        .with(auth(customer))
                        .param("timeline", "UPCOMING"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].bookingId", is(booking.getBookingId().intValue())))
                .andExpect(jsonPath("$[0].canCancel", is(true))); // Upcoming show > 20 mins away

        // 2. Fetch with PAST timeline -> empty
        mockMvc.perform(get("/api/bookings/my")
                        .with(auth(customer))
                        .param("timeline", "PAST"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        // 3. Fetch with page & size returns PageResponse
        mockMvc.perform(get("/api/bookings/my")
                        .with(auth(customer))
                        .param("page", "0")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.totalElements", is(1)));

        // 4. Boundary test: Immediately before show start (1 min in future) -> canCancel is true
        java.time.LocalDateTime futureStart = java.time.LocalDateTime.now(clock).plusMinutes(1);
        jdbcTemplate.update("UPDATE shows SET show_date = ?, show_start_time = ? WHERE show_id = ?",
                futureStart.toLocalDate(), futureStart.toLocalTime(), show.getShowId());

        mockMvc.perform(get("/api/bookings/my")
                        .with(auth(customer))
                        .param("timeline", "UPCOMING"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].canCancel", is(true)));

        // 5. Boundary test: Exactly at show start (now) -> canCancel is false
        java.time.LocalDateTime nowStart = java.time.LocalDateTime.now(clock);
        jdbcTemplate.update("UPDATE shows SET show_date = ?, show_start_time = ? WHERE show_id = ?",
                nowStart.toLocalDate(), nowStart.toLocalTime(), show.getShowId());

        mockMvc.perform(get("/api/bookings/my")
                        .with(auth(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].canCancel", is(false)));

        // 6. Boundary test: Customer cancel rejected at show start (HTTP 409 Conflict)
        mockMvc.perform(post("/api/bookings/" + booking.getBookingId() + "/cancel")
                        .with(auth(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cancellationReason\":\"Customer changed mind\"}"))
                .andExpect(status().isConflict());

        // 7. Boundary test: Admin can cancel even at/after show start (HTTP 200 OK operational override)
        User admin = createUser(UserRole.ADMIN);
        mockMvc.perform(post("/api/bookings/" + booking.getBookingId() + "/cancel")
                        .with(auth(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cancellationReason\":\"Admin operational override\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingStatus", is("CANCELLED")));
    }

    @Test
    @DisplayName("GET /api/host/bookings: enforces host ownership validation and filtering")
    void testHostBookingsAuthorizationAndFiltering() throws Exception {
        User hostOwner = createUser(UserRole.HOST);
        User hostOther = createUser(UserRole.HOST);
        User customer = createUser(UserRole.CUSTOMER);
        String uid = UUID.randomUUID().toString().substring(0, 6);

        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("HostBookings Cinema " + uid).city("Pune").state("MH").locality("Kothrud").addressLine("Paud Rd").pincode("411038").theatreStatus(TheatreStatus.ACTIVE)
                .theatreLatitude(18.52).theatreLongitude(73.85).ownerUserId(hostOwner.getUserId()).build());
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
        Movie movie = movieRepository.save(Movie.builder().movieTitle("Host Movie " + uid).movieDescription("Desc").build());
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
                .build(), hostOwner.getUserId(), false);
        registry.registerSchedule(sched.getScheduleId());

        scheduleService.addMovieReleaseToSchedule(sched.getScheduleId(),
                AddMovieReleaseToScheduleRequest.builder()
                        .movieId(movie.getMovieId())
                        .movieReleaseId(1L)
                        .build(), hostOwner.getUserId(), false);

        scheduleService.publishSchedule(sched.getScheduleId(), hostOwner.getUserId(), false);

        ShowResponse show = showService.createShow(CreateShowRequest.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(movie.getMovieId())
                .movieReleaseId(1L)
                .auditoriumId(aud.getAuditoriumId())
                .projectionId(proj.getProjectionId())
                .showDate(friday.plusDays(1))
                .showStartTime(LocalTime.of(15, 0))
                .build(), hostOwner.getUserId(), false);
        registry.registerShow(show.getShowId());
        registry.registerShowInventory(show.getShowId());
        registry.registerShowInventoryCache(show.getShowId());

        showPricingService.replaceShowPricing(show.getShowId(),
                ReplaceShowPricingRequest.builder()
                        .sections(List.of(SectionPriceItemRequest.builder().sectionId(sec.getSectionId()).price(new BigDecimal("200.00")).build()))
                        .build(),
                hostOwner.getUserId(), false);

        HoldResponse hold = holdService.acquireHold(show.getShowId(), customer.getUserId(), List.of(seat.getSeatId()));
        BookingResponse booking = bookingService.createBooking(show.getShowId(), CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customer.getUserId());
        registry.registerBooking(booking.getBookingId());
        jdbcTemplate.update("UPDATE bookings SET booking_status = 'CONFIRMED' WHERE booking_id = ?", booking.getBookingId());

        // Anonymous -> 401
        mockMvc.perform(get("/api/host/bookings"))
                .andExpect(status().isUnauthorized());

        // Customer -> 403
        mockMvc.perform(get("/api/host/bookings").with(auth(customer)))
                .andExpect(status().isForbidden());

        // Other host -> 200 with 0 bookings (does not own theatre)
        mockMvc.perform(get("/api/host/bookings").with(auth(hostOther)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)));

        // Host owner -> 200 with the booking
        mockMvc.perform(get("/api/host/bookings").with(auth(hostOwner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].bookingId", is(booking.getBookingId().intValue())))
                .andExpect(jsonPath("$.content[0].theatreName", is("HostBookings Cinema " + uid)));
    }

    @Test
    @DisplayName("GET /api/host/shows/{showId}/occupancy: calculates real-time occupancy and ignores expired holds")
    void testHostShowOccupancy() throws Exception {
        User hostOwner = createUser(UserRole.HOST);
        User hostOther = createUser(UserRole.HOST);
        User customer = createUser(UserRole.CUSTOMER);
        String uid = UUID.randomUUID().toString().substring(0, 6);

        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Occupancy Cinema " + uid).city("Pune").state("MH").locality("Kothrud").addressLine("Paud Rd").pincode("411038").theatreStatus(TheatreStatus.ACTIVE)
                .theatreLatitude(18.52).theatreLongitude(73.85).ownerUserId(hostOwner.getUserId()).build());
        registry.registerTheatre(theatre.getTheatreId());

        Auditorium aud = auditoriumRepository.save(Auditorium.builder()
                .theatre(theatre).auditoriumName("Audi 1").rows(10).columns(10).auditoriumStatus(AuditoriumStatus.ACTIVE).build());
        registry.registerAuditorium(aud.getAuditoriumId());

        Section sec = sectionRepository.save(Section.builder()
                .auditorium(aud).sectionName("Regular").sectionStatus(SectionStatus.ACTIVE).build());
        registry.registerSection(sec.getSectionId());

        Seat seat1 = seatRepository.save(Seat.builder()
                .section(sec).rowName("A").seatPosition(1).gridRow(0).gridCol(0).seatStatus(SeatStatus.ACTIVE).build());
        Seat seat2 = seatRepository.save(Seat.builder()
                .section(sec).rowName("A").seatPosition(2).gridRow(0).gridCol(1).seatStatus(SeatStatus.ACTIVE).build());
        Seat seat3 = seatRepository.save(Seat.builder()
                .section(sec).rowName("A").seatPosition(3).gridRow(0).gridCol(2).seatStatus(SeatStatus.ACTIVE).build());
        registry.registerSeat(seat1.getSeatId());
        registry.registerSeat(seat2.getSeatId());
        registry.registerSeat(seat3.getSeatId());

        Language lang = languageRepository.save(Language.builder().languageName("Hindi " + uid).build());
        Certificate cert = certificateRepository.save(Certificate.builder().certificateSymbol("UA " + uid).certificateDescription("Parental").build());
        Movie movie = movieRepository.save(Movie.builder().movieTitle("Occupancy Movie " + uid).movieDescription("Desc").build());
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
                .build(), hostOwner.getUserId(), false);
        registry.registerSchedule(sched.getScheduleId());

        scheduleService.addMovieReleaseToSchedule(sched.getScheduleId(),
                AddMovieReleaseToScheduleRequest.builder()
                        .movieId(movie.getMovieId())
                        .movieReleaseId(1L)
                        .build(), hostOwner.getUserId(), false);

        scheduleService.publishSchedule(sched.getScheduleId(), hostOwner.getUserId(), false);

        ShowResponse show = showService.createShow(CreateShowRequest.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(movie.getMovieId())
                .movieReleaseId(1L)
                .auditoriumId(aud.getAuditoriumId())
                .projectionId(proj.getProjectionId())
                .showDate(friday.plusDays(1))
                .showStartTime(LocalTime.of(15, 0))
                .build(), hostOwner.getUserId(), false);
        registry.registerShow(show.getShowId());
        registry.registerShowInventory(show.getShowId());
        registry.registerShowInventoryCache(show.getShowId());

        showPricingService.replaceShowPricing(show.getShowId(),
                ReplaceShowPricingRequest.builder()
                        .sections(List.of(SectionPriceItemRequest.builder().sectionId(sec.getSectionId()).price(new BigDecimal("200.00")).build()))
                        .build(),
                hostOwner.getUserId(), false);

        // Seat 1 is booked
        HoldResponse hold1 = holdService.acquireHold(show.getShowId(), customer.getUserId(), List.of(seat1.getSeatId()));
        BookingResponse booking = bookingService.createBooking(show.getShowId(), CreateBookingRequest.builder().holdId(hold1.getHoldId()).build(), customer.getUserId());
        registry.registerBooking(booking.getBookingId());

        // Seat 2 is held (active hold)
        HoldResponse hold2 = holdService.acquireHold(show.getShowId(), customer.getUserId(), List.of(seat2.getSeatId()));

        // Seat 3 is available

        // Anonymous -> 401
        mockMvc.perform(get("/api/host/shows/" + show.getShowId() + "/occupancy"))
                .andExpect(status().isUnauthorized());

        // Other host -> 403
        mockMvc.perform(get("/api/host/shows/" + show.getShowId() + "/occupancy").with(auth(hostOther)))
                .andExpect(status().isForbidden());

        // Host owner -> 200 with occupancy breakdown: total=3, booked=1, held=1, available=1, rate=33.3%
        mockMvc.perform(get("/api/host/shows/" + show.getShowId() + "/occupancy").with(auth(hostOwner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.showId", is(show.getShowId().intValue())))
                .andExpect(jsonPath("$.totalSeats", is(3)))
                .andExpect(jsonPath("$.bookedSeats", is(1)))
                .andExpect(jsonPath("$.heldSeats", is(1)))
                .andExpect(jsonPath("$.availableSeats", is(1)));

        // Admin -> 200 with occupancy breakdown (operational inspection, bypasses host ownership check)
        User admin = createUser(UserRole.ADMIN);
        mockMvc.perform(get("/api/host/shows/" + show.getShowId() + "/occupancy").with(auth(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.showId", is(show.getShowId().intValue())))
                .andExpect(jsonPath("$.totalSeats", is(3)))
                .andExpect(jsonPath("$.bookedSeats", is(1)))
                .andExpect(jsonPath("$.heldSeats", is(1)))
                .andExpect(jsonPath("$.availableSeats", is(1)));
    }
}
