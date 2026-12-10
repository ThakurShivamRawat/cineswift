package com.cineswift.theatre;

import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.internal.entity.Booking;
import com.cineswift.booking.internal.entity.BookingSeat;
import com.cineswift.booking.internal.entity.ShowInventory;
import com.cineswift.booking.internal.repository.BookingRepository;
import com.cineswift.booking.internal.repository.BookingSeatRepository;
import com.cineswift.booking.internal.repository.ShowInventoryRepository;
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
import com.cineswift.theatre.api.service.AuditoriumService;
import com.cineswift.theatre.api.service.SeatService;
import com.cineswift.theatre.api.service.SectionService;
import com.cineswift.theatre.api.service.TheatreService;
import com.cineswift.theatre.internal.model.Auditorium;
import com.cineswift.theatre.internal.model.Seat;
import com.cineswift.theatre.internal.model.Section;
import com.cineswift.theatre.internal.model.Theatre;
import com.cineswift.theatre.internal.repository.AuditoriumRepository;
import com.cineswift.theatre.internal.repository.SeatRepository;
import com.cineswift.theatre.internal.repository.SectionRepository;
import com.cineswift.theatre.internal.repository.TheatreRepository;
import com.cineswift.test.util.TestFixtureRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.ObjectProvider;
import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
import com.cineswift.user.api.service.UserService;
import com.cineswift.user.internal.model.User;
import com.cineswift.user.internal.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_CLASS)
class TheatreThreeStateLifecycleIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TheatreService theatreService;

    @Autowired
    private AuditoriumService auditoriumService;

    @Autowired
    private SectionService sectionService;

    @Autowired
    private SeatService seatService;

    @Autowired
    private UserService userService;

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
    private ScheduleRepository scheduleRepository;

    @Autowired
    private java.time.Clock clock;

    @Autowired
    private ShowRepository showRepository;

    @Autowired
    private ShowInventoryRepository showInventoryRepository;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private BookingSeatRepository bookingSeatRepository;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private MovieReleaseRepository movieReleaseRepository;

    @Autowired
    private LanguageRepository languageRepository;

    @Autowired
    private CertificateRepository certificateRepository;

    @Autowired
    private ProjectionRepository projectionRepository;

    @Autowired
    private MovieProjectionRepository movieProjectionRepository;

    @Autowired
    private ScheduleMovieReleaseRepository scheduleMovieReleaseRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;

    @BeforeEach
    void setUp() {
        this.registry = registryProvider.getIfAvailable();
    }

    @AfterEach
    void tearDown() {
        if (registry != null) {
            registry.cleanUp();
        }
    }

    private User createHost(UserAccountStatus status) {
        User user = userRepository.save(User.builder()
                .userFullName("Host " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1987, 4, 12))
                .userEmail("host_" + UUID.randomUUID().toString().substring(0, 8) + "@threestate.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.HOST)
                .userAccountStatus(status)
                .build());
        if (registry != null) {
            registry.registerUser(user.getUserId());
        }
        return user;
    }

    private User createAdmin() {
        User user = userRepository.save(User.builder()
                .userFullName("Admin " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1983, 2, 10))
                .userEmail("admin_" + UUID.randomUUID().toString().substring(0, 8) + "@threestate.com")
                .passwordHash(passwordEncoder.encode("AdminPass123!"))
                .userRole(UserRole.ADMIN)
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
                .userDob(LocalDate.of(1997, 8, 22))
                .userEmail("cust_" + UUID.randomUUID().toString().substring(0, 8) + "@threestate.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.CUSTOMER)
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

    private record Hierarchy(Theatre theatre, Auditorium auditorium, Section section, Seat seat1, Seat seat2) {}

    private Hierarchy createActiveHierarchy(Long hostUserId) {
        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Cinema " + UUID.randomUUID().toString().substring(0, 6))
                .theatreLatitude(12.9716)
                .theatreLongitude(77.5946)
                .theatreStatus(TheatreStatus.ACTIVE)
                .state("Karnataka")
                .city("Bangalore")
                .locality("Indiranagar")
                .addressLine("100 Feet Rd")
                .pincode("560038")
                .ownerUserId(hostUserId)
                .build());

        Auditorium auditorium = auditoriumRepository.save(Auditorium.builder()
                .theatre(theatre)
                .auditoriumName("Screen 1")
                .rows(10)
                .columns(10)
                .auditoriumStatus(AuditoriumStatus.ACTIVE)
                .build());

        Section section = sectionRepository.save(Section.builder()
                .auditorium(auditorium)
                .sectionName("PRIME")
                .sectionStatus(SectionStatus.ACTIVE)
                .build());

        Seat seat1 = seatRepository.save(Seat.builder()
                .section(section)
                .auditorium(auditorium)
                .rowName("A")
                .seatPosition(1)
                .gridRow(0)
                .gridCol(0)
                .seatStatus(SeatStatus.ACTIVE)
                .build());

        Seat seat2 = seatRepository.save(Seat.builder()
                .section(section)
                .auditorium(auditorium)
                .rowName("A")
                .seatPosition(2)
                .gridRow(0)
                .gridCol(1)
                .seatStatus(SeatStatus.ACTIVE)
                .build());

        if (registry != null) {
            registry.registerTheatre(theatre.getTheatreId());
            registry.registerAuditorium(auditorium.getAuditoriumId());
            registry.registerSection(section.getSectionId());
            registry.registerSeat(seat1.getSeatId());
            registry.registerSeat(seat2.getSeatId());
        }

        return new Hierarchy(theatre, auditorium, section, seat1, seat2);
    }

    @Test
    @DisplayName("1. Soft delete cascades DELETED status downward and database rows remain intact")
    void softDeleteCascadesToDeletedAndKeepsRows() throws Exception {
        User host = createHost(UserAccountStatus.ACTIVE);
        Hierarchy h = createActiveHierarchy(host.getUserId());

        // Perform DELETE on theatre as host
        mockMvc.perform(delete("/api/theatres/{theatreId}", h.theatre().getTheatreId())
                        .with(hostAuth(host.getUserId())))
                .andExpect(status().isNoContent());

        // Check DB rows are NOT deleted, but statuses are DELETED
        Theatre th = theatreRepository.findById(h.theatre().getTheatreId()).orElseThrow();
        assertThat(th.getTheatreStatus()).isEqualTo(TheatreStatus.DELETED);

        Auditorium aud = auditoriumRepository.findById(h.auditorium().getAuditoriumId()).orElseThrow();
        assertThat(aud.getAuditoriumStatus()).isEqualTo(AuditoriumStatus.DELETED);

        Section sec = sectionRepository.findById(h.section().getSectionId()).orElseThrow();
        assertThat(sec.getSectionStatus()).isEqualTo(SectionStatus.DELETED);

        Seat s1 = seatRepository.findById(h.seat1().getSeatId()).orElseThrow();
        assertThat(s1.getSeatStatus()).isEqualTo(SeatStatus.DELETED);

        Seat s2 = seatRepository.findById(h.seat2().getSeatId()).orElseThrow();
        assertThat(s2.getSeatStatus()).isEqualTo(SeatStatus.DELETED);
    }

    @Test
    @DisplayName("2. Parent deactivation cascades INACTIVE to active descendants but NEVER downgrades DELETED descendants")
    void deactivationNeverDowngradesDeletedChildren() {
        User host = createHost(UserAccountStatus.ACTIVE);
        User admin = createAdmin();
        Hierarchy h = createActiveHierarchy(host.getUserId());

        // Soft delete seat2 first (admin-only)
        seatService.deleteSeat(h.seat2().getSeatId(), admin.getUserId(), true);
        assertThat(seatRepository.findById(h.seat2().getSeatId()).orElseThrow().getSeatStatus())
                .isEqualTo(SeatStatus.DELETED);

        // Deactivate theatre
        theatreService.deactivateTheatre(h.theatre().getTheatreId(), host.getUserId(), false);

        // Active children become INACTIVE
        assertThat(theatreRepository.findById(h.theatre().getTheatreId()).orElseThrow().getTheatreStatus())
                .isEqualTo(TheatreStatus.INACTIVE);
        assertThat(auditoriumRepository.findById(h.auditorium().getAuditoriumId()).orElseThrow().getAuditoriumStatus())
                .isEqualTo(AuditoriumStatus.INACTIVE);
        assertThat(sectionRepository.findById(h.section().getSectionId()).orElseThrow().getSectionStatus())
                .isEqualTo(SectionStatus.INACTIVE);
        assertThat(seatRepository.findById(h.seat1().getSeatId()).orElseThrow().getSeatStatus())
                .isEqualTo(SeatStatus.INACTIVE);

        // Already-DELETED seat2 remains DELETED (MUST NOT be downgraded to INACTIVE!)
        assertThat(seatRepository.findById(h.seat2().getSeatId()).orElseThrow().getSeatStatus())
                .isEqualTo(SeatStatus.DELETED);
    }

    @Test
    @DisplayName("3. Host account deactivation cascades INACTIVE to active resources and preserves DELETED resources")
    void hostDeactivationPreservesDeletedResources() {
        User host = createHost(UserAccountStatus.ACTIVE);
        User admin = createAdmin();
        Hierarchy h = createActiveHierarchy(host.getUserId());

        // Soft delete seat2 (admin-only)
        seatService.deleteSeat(h.seat2().getSeatId(), admin.getUserId(), true);
        assertThat(seatRepository.findById(h.seat2().getSeatId()).orElseThrow().getSeatStatus())
                .isEqualTo(SeatStatus.DELETED);

        // Suspend host account via admin
        userService.adminSuspendUser(host.getUserId(), admin.getUserId());

        // Active resources became INACTIVE
        assertThat(theatreRepository.findById(h.theatre().getTheatreId()).orElseThrow().getTheatreStatus())
                .isEqualTo(TheatreStatus.INACTIVE);
        assertThat(auditoriumRepository.findById(h.auditorium().getAuditoriumId()).orElseThrow().getAuditoriumStatus())
                .isEqualTo(AuditoriumStatus.INACTIVE);
        assertThat(sectionRepository.findById(h.section().getSectionId()).orElseThrow().getSectionStatus())
                .isEqualTo(SectionStatus.INACTIVE);
        assertThat(seatRepository.findById(h.seat1().getSeatId()).orElseThrow().getSeatStatus())
                .isEqualTo(SeatStatus.INACTIVE);

        // DELETED seat2 remains DELETED
        assertThat(seatRepository.findById(h.seat2().getSeatId()).orElseThrow().getSeatStatus())
                .isEqualTo(SeatStatus.DELETED);

        // Reactivating host account leaves all resources INACTIVE / DELETED (reactivation of host does NOT reactivate resources)
        userService.adminReactivateUser(host.getUserId(), admin.getUserId());
        assertThat(theatreRepository.findById(h.theatre().getTheatreId()).orElseThrow().getTheatreStatus())
                .isEqualTo(TheatreStatus.INACTIVE);
        assertThat(seatRepository.findById(h.seat2().getSeatId()).orElseThrow().getSeatStatus())
                .isEqualTo(SeatStatus.DELETED);
    }

    @Test
    @DisplayName("4. Soft-deleted resources return 404 to host callers and are excluded from host listings")
    void hostAccessToDeletedResourcesReturns404() throws Exception {
        User host = createHost(UserAccountStatus.ACTIVE);
        Hierarchy h = createActiveHierarchy(host.getUserId());

        // Delete theatre
        theatreService.deleteTheatre(h.theatre().getTheatreId(), host.getUserId(), false);

        Long tid = h.theatre().getTheatreId();
        Long aid = h.auditorium().getAuditoriumId();
        Long secId = h.section().getSectionId();
        Long sid = h.seat1().getSeatId();

        // Host direct lookups return 404
        mockMvc.perform(get("/api/theatres/{theatreId}", tid).with(hostAuth(host.getUserId())))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/auditoriums/{auditoriumId}", aid).with(hostAuth(host.getUserId())))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/sections/{sectionId}", secId).with(hostAuth(host.getUserId())))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/seats/{seatId}", sid).with(hostAuth(host.getUserId())))
                .andExpect(status().isNotFound());

        // Host update / deactivate / reactivate return 404
        mockMvc.perform(post("/api/theatres/{theatreId}/deactivate", tid).with(hostAuth(host.getUserId())))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/theatres/{theatreId}/reactivate", tid).with(hostAuth(host.getUserId())))
                .andExpect(status().isNotFound());

        // Host listing does not contain deleted theatre
        mockMvc.perform(get("/api/theatres/mine").with(hostAuth(host.getUserId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.theatreId == " + tid + ")]").doesNotExist());
    }

    @Test
    @DisplayName("5. Only ADMIN can restore DELETED resources; restoration is strictly non-cascading")
    void onlyAdminCanRestoreDeletedResources() throws Exception {
        User host = createHost(UserAccountStatus.ACTIVE);
        User admin = createAdmin();
        Hierarchy h = createActiveHierarchy(host.getUserId());

        // Soft delete theatre
        theatreService.deleteTheatre(h.theatre().getTheatreId(), host.getUserId(), false);

        Long tid = h.theatre().getTheatreId();
        Long aid = h.auditorium().getAuditoriumId();

        // Host forbidden on restore
        mockMvc.perform(post("/api/theatres/{theatreId}/restore", tid).with(hostAuth(host.getUserId())))
                .andExpect(status().isForbidden());

        // Admin cannot restore child auditorium while parent theatre is still DELETED
        mockMvc.perform(post("/api/auditoriums/{auditoriumId}/restore", aid).with(adminAuth(admin.getUserId())))
                .andExpect(status().isConflict());

        // Admin restores theatre -> succeeds
        mockMvc.perform(post("/api/theatres/{theatreId}/restore", tid).with(adminAuth(admin.getUserId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.theatreStatus").value("ACTIVE"));

        // Non-cascading: child auditorium remains DELETED
        assertThat(auditoriumRepository.findById(aid).orElseThrow().getAuditoriumStatus())
                .isEqualTo(AuditoriumStatus.DELETED);

        // Now admin can restore auditorium because parent theatre is ACTIVE
        mockMvc.perform(post("/api/auditoriums/{auditoriumId}/restore", aid).with(adminAuth(admin.getUserId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.auditoriumStatus").value("ACTIVE"));
    }

    @Test
    @DisplayName("6. Customer visibility: customers see only ACTIVE resources in an eligible hierarchy")
    void customerVisibilityRules() throws Exception {
        User host = createHost(UserAccountStatus.ACTIVE);
        User customer = createCustomer();
        Hierarchy h = createActiveHierarchy(host.getUserId());

        Long tid = h.theatre().getTheatreId();

        // Active theatre is discoverable
        mockMvc.perform(get("/api/theatres/{theatreId}", tid).with(customerAuth(customer.getUserId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.theatreStatus").value("ACTIVE"));

        // Deactivate theatre -> Customer receives 404
        theatreService.deactivateTheatre(tid, host.getUserId(), false);
        mockMvc.perform(get("/api/theatres/{theatreId}", tid).with(customerAuth(customer.getUserId())))
                .andExpect(status().isNotFound());

        // Delete theatre -> Customer receives 404
        theatreService.deleteTheatre(tid, host.getUserId(), false);
        mockMvc.perform(get("/api/theatres/{theatreId}", tid).with(customerAuth(customer.getUserId())))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("7. Soft deletion guard: blocked by active holds and active bookings on scheduled shows")
    void deletionGuardsEnforcedForPhysicalHierarchy() {
        User host = createHost(UserAccountStatus.ACTIVE);
        User admin = createAdmin();
        User customer = createCustomer();
        Hierarchy h = createActiveHierarchy(host.getUserId());

        // Setup movie, projection, schedule, scheduled show
        Language lang = languageRepository.save(Language.builder().languageName("English " + UUID.randomUUID()).build());
        Certificate cert = certificateRepository.save(Certificate.builder().certificateSymbol("PG-" + UUID.randomUUID().toString().substring(0, 6)).certificateDescription("PG").build());
        Movie movie = movieRepository.save(Movie.builder().movieTitle("Guard Movie " + UUID.randomUUID()).movieDescription("Desc").build());
        Projection proj = projectionRepository.save(Projection.builder().projectionName("Digital-" + UUID.randomUUID().toString().substring(0, 6)).build());

        movieProjectionRepository.save(MovieProjection.builder()
                .id(new MovieProjectionId(movie.getMovieId(), proj.getProjectionId()))
                .movie(movie).projection(proj).build());

        MovieRelease release = movieReleaseRepository.save(MovieRelease.builder()
                .id(new MovieReleaseId(movie.getMovieId(), 1L))
                .movie(movie).language(lang).certificate(cert).movieDuration(120)
                .releaseDate(LocalDate.now(clock).minusDays(5)).build());

        Schedule schedule = scheduleRepository.save(Schedule.builder()
                .theatreId(h.theatre().getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(5))
                .bookingStartDate(LocalDate.now(clock)).build());

        scheduleMovieReleaseRepository.save(ScheduleMovieRelease.builder()
                .id(new ScheduleMovieReleaseId(schedule.getScheduleId(), movie.getMovieId(), release.getId().getMovieReleaseId()))
                .schedule(schedule).build());

        Show show = showRepository.save(Show.builder()
                .scheduleId(schedule.getScheduleId())
                .movieId(movie.getMovieId())
                .movieReleaseId(release.getId().getMovieReleaseId())
                .auditoriumId(h.auditorium().getAuditoriumId())
                .projectionId(proj.getProjectionId())
                .showDate(LocalDate.now(clock).plusDays(2))
                .showStartTime(LocalTime.of(19, 0))
                .showStatus(ShowStatus.SCHEDULED).build());
        if (registry != null) {
            registry.registerShow(show.getShowId());
            registry.registerShowInventoryCache(show.getShowId());
            registry.registerShowInventoryCache(show.getShowId());
        }

        // SCHEDULED show blocks manual soft deletion of Theatre and Auditorium
        assertThatThrownBy(() -> theatreService.deleteTheatre(h.theatre().getTheatreId(), host.getUserId(), false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("scheduled");

        assertThatThrownBy(() -> auditoriumService.deleteAuditorium(h.auditorium().getAuditoriumId(), host.getUserId(), false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("scheduled");

        // Add active booking on seat1
        Booking booking = bookingRepository.save(Booking.builder()
                .bookingReference("BK-" + UUID.randomUUID().toString().substring(0, 8))
                .holdId(UUID.randomUUID().toString())
                .userId(customer.getUserId())
                .showId(show.getShowId())
                .bookingStatus(BookingStatus.CONFIRMED)
                .totalAmount(BigDecimal.valueOf(150.0))
                .paymentDeadline(Instant.now().plusSeconds(600))
                .bookingTime(Instant.now()).build());

        ShowInventory inventory = showInventoryRepository.save(ShowInventory.builder()
                .showId(show.getShowId())
                .seatId(h.seat1().getSeatId())
                .status(com.cineswift.booking.api.model.ShowInventoryStatus.BOOKED)
                .build());

        BookingSeat bookingSeat = bookingSeatRepository.save(BookingSeat.builder()
                .bookingId(booking.getBookingId())
                .showId(show.getShowId())
                .seatId(h.seat1().getSeatId())
                .sectionId(h.section().getSectionId())
                .showInventoryId(inventory.getShowInventoryId())
                .seatStatus(com.cineswift.booking.api.model.BookingSeatStatus.BOOKED)
                .price(BigDecimal.valueOf(150.0)).build());

        if (registry != null) {
            registry.registerBookingSeat(bookingSeat.getBookingSeatId());
            registry.registerBooking(booking.getBookingId());
            registry.registerShowInventory(inventory.getShowInventoryId());
            registry.registerShow(show.getShowId());
            registry.registerShowInventoryCache(show.getShowId());
            registry.registerScheduleMovieRelease(schedule.getScheduleId(), movie.getMovieId(), release.getId().getMovieReleaseId());
            registry.registerSchedule(schedule.getScheduleId());
            registry.registerMovieRelease(movie.getMovieId(), release.getId().getMovieReleaseId());
            registry.registerMovieProjection(movie.getMovieId(), proj.getProjectionId());
            registry.registerMovie(movie.getMovieId());
            registry.registerProjection(proj.getProjectionId());
            registry.registerCertificate(cert.getCertificateId());
            registry.registerLanguage(lang.getLanguageId());
        }

        // Active booking blocks Section and Seat soft-deletion
        assertThatThrownBy(() -> seatService.deleteSeat(h.seat1().getSeatId(), admin.getUserId(), true))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("booking");

        assertThatThrownBy(() -> sectionService.deleteSection(h.section().getSectionId(), admin.getUserId(), true))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("booking");
    }
}
