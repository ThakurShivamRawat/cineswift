package com.cineswift.theatre;

import com.cineswift.booking.api.dto.inventory.ShowInventoryResponse;
import com.cineswift.booking.api.model.BookingSeatStatus;
import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.booking.api.service.ShowInventoryService;
import com.cineswift.booking.internal.entity.Booking;
import com.cineswift.booking.internal.entity.BookingSeat;
import com.cineswift.booking.internal.repository.BookingRepository;
import com.cineswift.booking.internal.repository.BookingSeatRepository;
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
import com.cineswift.show.api.service.ShowService;
import com.cineswift.show.api.spi.ShowInventoryProvisioner;
import com.cineswift.show.internal.model.Show;
import com.cineswift.show.internal.repository.ShowRepository;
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
import com.cineswift.ticket.api.model.TicketStatus;
import com.cineswift.ticket.api.service.TicketService;
import com.cineswift.ticket.internal.entity.Ticket;
import com.cineswift.ticket.internal.repository.TicketRepository;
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
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ResourceVisibilityAndInventoryIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ShowInventoryProvisioner showInventoryProvisioner;

    @Autowired
    private ShowInventoryService showInventoryService;

    @Autowired
    private ShowService showService;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private java.time.Clock clock;

    @Autowired
    private TicketService ticketService;

    @Autowired
    private TheatreRepository theatreRepository;

    @Autowired
    private AuditoriumRepository auditoriumRepository;

    @Autowired
    private SectionRepository sectionRepository;

    @Autowired
    private SeatRepository seatRepository;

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
    private ScheduleRepository scheduleRepository;

    @Autowired
    private ScheduleMovieReleaseRepository scheduleMovieReleaseRepository;

    @Autowired
    private ShowRepository showRepository;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private BookingSeatRepository bookingSeatRepository;

    @Autowired
    private com.cineswift.booking.internal.repository.ShowInventoryRepository showInventoryRepository;

    @Autowired
    private TicketRepository ticketRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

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
                .userDob(LocalDate.of(1987, 8, 10))
                .userEmail("host_" + UUID.randomUUID().toString().substring(0, 8) + "@vis.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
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
                .userDob(LocalDate.of(1993, 11, 22))
                .userEmail("cust_" + UUID.randomUUID().toString().substring(0, 8) + "@vis.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.CUSTOMER)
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
                .userEmail("admin_" + UUID.randomUUID().toString().substring(0, 8) + "@vis.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.ADMIN)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        if (registry != null) {
            registry.registerUser(user.getUserId());
        }
        return user;
    }

    private RequestPostProcessor adminAuth(Long userId) {
        return jwt()
                .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ADMIN"))
                .jwt(j -> j.subject(userId.toString()).claim("role", "ADMIN"));
    }

    private RequestPostProcessor hostAuth(Long userId) {
        return jwt()
                .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_HOST"))
                .jwt(j -> j.subject(userId.toString()).claim("role", "HOST"));
    }

    private RequestPostProcessor customerAuth(Long userId) {
        return jwt()
                .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_CUSTOMER"))
                .jwt(j -> j.subject(userId.toString()).claim("role", "CUSTOMER"));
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
    @DisplayName("1. Case A: Single inactive seat or section excluded from inventory without ShowInventoryIntegrityException")
    void singleInactiveSeatOrSectionExcludedFromInventoryWithoutIntegrityException() {
        User host = createHost();
        User customer = createCustomer();

        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Vis Cinema " + UUID.randomUUID().toString().substring(0, 6))
                .theatreLatitude(12.97)
                .theatreLongitude(77.59)
                .theatreStatus(TheatreStatus.ACTIVE)
                .state("KA")
                .city("BLR")
                .locality("Indiranagar")
                .addressLine("100 Feet Rd")
                .pincode("560038")
                .ownerUserId(host.getUserId())
                .build());

        Auditorium aud = auditoriumRepository.save(Auditorium.builder()
                .theatre(theatre)
                .auditoriumName("Audi 1")
                .rows(10)
                .columns(10)
                .auditoriumStatus(AuditoriumStatus.ACTIVE)
                .build());

        // Section 1 is ACTIVE
        Section sec1 = sectionRepository.save(Section.builder()
                .auditorium(aud)
                .sectionName("Standard Active")
                .sectionStatus(SectionStatus.ACTIVE)
                .build());

        // Seat 1 is ACTIVE, Seat 2 is INACTIVE
        Seat seat1 = seatRepository.save(Seat.builder()
                .section(sec1)
                .rowName("A")
                .seatPosition(1)
                .gridRow(0)
                .gridCol(0)
                .seatStatus(SeatStatus.ACTIVE)
                .build());

        Seat seat2 = seatRepository.save(Seat.builder()
                .section(sec1)
                .rowName("A")
                .seatPosition(2)
                .gridRow(0)
                .gridCol(1)
                .seatStatus(SeatStatus.INACTIVE)
                .build());

        // Section 2 is INACTIVE
        Section sec2 = sectionRepository.save(Section.builder()
                .auditorium(aud)
                .sectionName("Balcony Inactive")
                .sectionStatus(SectionStatus.INACTIVE)
                .build());

        Seat seat3 = seatRepository.save(Seat.builder()
                .section(sec2)
                .rowName("B")
                .seatPosition(1)
                .gridRow(1)
                .gridCol(0)
                .seatStatus(SeatStatus.ACTIVE)
                .build());

        Schedule sched = scheduleRepository.save(Schedule.builder()
                .theatreId(theatre.getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(7))
                .bookingStartDate(LocalDate.now(clock))
                .scheduleStatus(com.cineswift.schedule.api.model.ScheduleStatus.ACTIVE)
                .build());

        MovieFixture mf = createMovieFixture(sched);

        Show show = saveAndRegisterShow(Show.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(mf.movie().getMovieId())
                .movieReleaseId(mf.movieRelease().getId().getMovieReleaseId())
                .auditoriumId(aud.getAuditoriumId())
                .projectionId(mf.projection().getProjectionId())
                .showDate(LocalDate.now(clock).plusDays(2))
                .showStartTime(LocalTime.of(19, 0))
                .showStatus(ShowStatus.SCHEDULED)
                .build());

        // Provision inventory (provisions ACTIVE seats as AVAILABLE and non-DELETED INACTIVE seats/sections as INACTIVE)
        showInventoryProvisioner.provisionInventoryForShow(show.getShowId(), aud.getAuditoriumId());

        // Query inventory via service
        ShowInventoryResponse inventory = showInventoryService.getShowInventory(show.getShowId());

        assertThat(inventory).isNotNull();
        // Both non-deleted sections appear cleanly without ShowInventoryIntegrityException
        assertThat(inventory.getSections()).hasSize(2);
        var activeSectionInv = inventory.getSections().stream()
                .filter(s -> s.getSectionId().equals(sec1.getSectionId()))
                .findFirst().orElseThrow();
        assertThat(activeSectionInv.getSeats()).hasSize(2);
        assertThat(activeSectionInv.getSeats())
                .filteredOn(s -> s.getSeatId().equals(seat1.getSeatId()))
                .singleElement()
                .satisfies(s -> assertThat(s.getStatus()).isEqualTo(com.cineswift.booking.api.model.SeatAvailabilityStatus.AVAILABLE));
        assertThat(activeSectionInv.getSeats())
                .filteredOn(s -> s.getSeatId().equals(seat2.getSeatId()))
                .singleElement()
                .satisfies(s -> assertThat(s.getStatus()).isEqualTo(com.cineswift.booking.api.model.SeatAvailabilityStatus.INACTIVE));

        var inactiveSectionInv = inventory.getSections().stream()
                .filter(s -> s.getSectionId().equals(sec2.getSectionId()))
                .findFirst().orElseThrow();
        assertThat(inactiveSectionInv.getSeats()).hasSize(1);
        assertThat(inactiveSectionInv.getSeats().getFirst().getStatus())
                .isEqualTo(com.cineswift.booking.api.model.SeatAvailabilityStatus.INACTIVE);
    }

    @Test
    @DisplayName("2. Case B: Inactive theatre or auditorium returns 404 to customer/host but accessible to admin")
    void inactiveHierarchyReturns404ToCustomerAndHostButAccessibleToAdmin() throws Exception {
        User host = createHost();
        User customer = createCustomer();
        User admin = createAdmin();

        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Inactive Vis Cinema " + UUID.randomUUID().toString().substring(0, 6))
                .theatreLatitude(12.97)
                .theatreLongitude(77.59)
                .theatreStatus(TheatreStatus.ACTIVE)
                .state("KA")
                .city("BLR")
                .locality("Indiranagar")
                .addressLine("100 Feet Rd")
                .pincode("560038")
                .ownerUserId(host.getUserId())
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
                .sectionName("Standard")
                .sectionStatus(SectionStatus.ACTIVE)
                .build());

        seatRepository.save(Seat.builder()
                .section(sec)
                .rowName("A")
                .seatPosition(1)
                .gridRow(0)
                .gridCol(0)
                .seatStatus(SeatStatus.ACTIVE)
                .build());

        Schedule sched = scheduleRepository.save(Schedule.builder()
                .theatreId(theatre.getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(7))
                .bookingStartDate(LocalDate.now(clock))
                .scheduleStatus(com.cineswift.schedule.api.model.ScheduleStatus.ACTIVE)
                .build());

        MovieFixture mf = createMovieFixture(sched);

        Show show = saveAndRegisterShow(Show.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(mf.movie().getMovieId())
                .movieReleaseId(mf.movieRelease().getId().getMovieReleaseId())
                .auditoriumId(aud.getAuditoriumId())
                .projectionId(mf.projection().getProjectionId())
                .showDate(LocalDate.now(clock).plusDays(2))
                .showStartTime(LocalTime.of(19, 0))
                .showStatus(ShowStatus.SCHEDULED)
                .build());

        showInventoryProvisioner.provisionInventoryForShow(show.getShowId(), aud.getAuditoriumId());

        // Deactivate the theatre directly
        theatre.setTheatreStatus(TheatreStatus.INACTIVE);
        theatreRepository.saveAndFlush(theatre);

        User otherHost = createHost();

        // 1. GET /api/shows/{showId}
        // Customer receives 404
        mockMvc.perform(get("/api/shows/{showId}", show.getShowId()).with(customerAuth(customer.getUserId())))
                .andExpect(status().isNotFound());

        // Non-owning host receives 404
        mockMvc.perform(get("/api/shows/{showId}", show.getShowId()).with(hostAuth(otherHost.getUserId())))
                .andExpect(status().isNotFound());

        // Owning host retains management visibility (200 OK)
        mockMvc.perform(get("/api/shows/{showId}", show.getShowId()).with(hostAuth(host.getUserId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.showId").value(show.getShowId()));

        // Admin succeeds
        mockMvc.perform(get("/api/shows/{showId}", show.getShowId()).with(adminAuth(admin.getUserId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.showId").value(show.getShowId()));

        // 2. GET /api/shows/{showId}/inventory
        // Customer receives 404
        mockMvc.perform(get("/api/shows/{showId}/inventory", show.getShowId()).with(customerAuth(customer.getUserId())))
                .andExpect(status().isNotFound());

        // Non-owning host receives 404
        mockMvc.perform(get("/api/shows/{showId}/inventory", show.getShowId()).with(hostAuth(otherHost.getUserId())))
                .andExpect(status().isNotFound());

        // Owning host retains inventory visibility (200 OK)
        mockMvc.perform(get("/api/shows/{showId}/inventory", show.getShowId()).with(hostAuth(host.getUserId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.showId").value(show.getShowId()));

        // Admin succeeds
        mockMvc.perform(get("/api/shows/{showId}/inventory", show.getShowId()).with(adminAuth(admin.getUserId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.showId").value(show.getShowId()));
    }

    @Test
    @DisplayName("3. Historical bookings and tickets remain accessible when hierarchy is INACTIVE")
    void historicalBookingsAndTicketsRemainAccessible() throws Exception {
        User host = createHost();
        User customer = createCustomer();

        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Historical Cinema " + UUID.randomUUID().toString().substring(0, 6))
                .theatreLatitude(12.97)
                .theatreLongitude(77.59)
                .theatreStatus(TheatreStatus.ACTIVE)
                .state("KA")
                .city("BLR")
                .locality("Indiranagar")
                .addressLine("100 Feet Rd")
                .pincode("560038")
                .ownerUserId(host.getUserId())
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
                .sectionName("Standard")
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

        Booking booking = bookingRepository.save(Booking.builder()
                .bookingReference("BK-" + UUID.randomUUID().toString().substring(0, 8))
                .holdId(UUID.randomUUID().toString())
                .userId(customer.getUserId())
                .showId(show.getShowId())
                .bookingStatus(BookingStatus.CONFIRMED)
                .totalAmount(BigDecimal.valueOf(250.0))
                .paymentDeadline(Instant.now().minusSeconds(3600))
                .bookingTime(Instant.now().minusSeconds(86400))
                .build());

        showInventoryProvisioner.provisionInventoryForShow(show.getShowId(), aud.getAuditoriumId());
        var inv = showInventoryRepository.findByShowIdAndSeatId(show.getShowId(), seat.getSeatId()).orElseThrow();

        bookingSeatRepository.save(BookingSeat.builder()
                .bookingId(booking.getBookingId())
                .showId(show.getShowId())
                .sectionId(sec.getSectionId())
                .seatId(seat.getSeatId())
                .showInventoryId(inv.getShowInventoryId())
                .seatStatus(BookingSeatStatus.BOOKED)
                .price(BigDecimal.valueOf(250.0))
                .build());

        Ticket ticket = ticketRepository.save(Ticket.builder()
                .ticketNumber("TKT-" + UUID.randomUUID().toString().substring(0, 8))
                .bookingId(booking.getBookingId())
                .userId(customer.getUserId())
                .showId(show.getShowId())
                .status(TicketStatus.ACTIVE)
                .issuedAt(Instant.now().minusSeconds(86400))
                .createdAt(Instant.now().minusSeconds(86400))
                .build());

        // Now deactive theatre and cascade INACTIVE
        theatre.setTheatreStatus(TheatreStatus.INACTIVE);
        theatreRepository.saveAndFlush(theatre);
        aud.setAuditoriumStatus(AuditoriumStatus.INACTIVE);
        auditoriumRepository.saveAndFlush(aud);

        // Verify customer can still view their historical booking via REST API
        mockMvc.perform(get("/api/bookings/{bookingId}", booking.getBookingId()).with(customerAuth(customer.getUserId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingId").value(booking.getBookingId()))
                .andExpect(jsonPath("$.bookingStatus").value("CONFIRMED"));

        // Verify customer can still view their historical ticket via REST API
        mockMvc.perform(get("/api/tickets/booking/{bookingId}", booking.getBookingId()).with(customerAuth(customer.getUserId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ticketId").value(ticket.getTicketId()))
                .andExpect(jsonPath("$.ticketNumber").value(ticket.getTicketNumber()))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }
}
