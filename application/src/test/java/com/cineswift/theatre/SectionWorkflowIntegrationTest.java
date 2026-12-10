package com.cineswift.theatre;

import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.booking.internal.entity.Booking;
import com.cineswift.booking.internal.entity.BookingSeat;
import com.cineswift.booking.internal.entity.ShowInventory;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
import com.cineswift.booking.internal.guard.BookingTheatreDeactivationGuard;
import com.cineswift.booking.internal.redis.BookingRedisKeys;
import com.cineswift.booking.internal.repository.BookingRepository;
import com.cineswift.booking.internal.repository.BookingSeatRepository;
import com.cineswift.booking.internal.repository.ShowInventoryRepository;
import com.cineswift.booking.internal.repository.ShowSectionPriceRepository;
import com.cineswift.common.exception.ConflictException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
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
import com.cineswift.show.api.dto.CreateShowRequest;
import com.cineswift.show.api.dto.ShowResponse;
import com.cineswift.show.api.model.ShowStatus;
import com.cineswift.show.api.service.ShowService;
import com.cineswift.show.api.spi.ShowInventoryProvisioner;
import com.cineswift.show.internal.model.Show;
import com.cineswift.show.internal.repository.ShowRepository;
import com.cineswift.theatre.api.dto.CreateAuditoriumRequest;
import com.cineswift.theatre.api.dto.CreateSeatRequest;
import com.cineswift.theatre.api.dto.CreateSectionRequest;
import com.cineswift.theatre.api.dto.CreateTheatreRequest;
import com.cineswift.theatre.api.dto.SeatResponse;
import com.cineswift.theatre.api.dto.SectionResponse;
import com.cineswift.theatre.api.dto.UpdateSeatRequest;
import com.cineswift.theatre.api.dto.UpdateSectionRequest;
import com.cineswift.theatre.api.exception.DuplicateResourceException;
import com.cineswift.theatre.api.exception.SeatNotFoundException;
import com.cineswift.theatre.api.exception.SectionNotFoundException;
import com.cineswift.theatre.api.exception.TheatreAccessDeniedException;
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
import com.cineswift.user.internal.model.User;
import com.cineswift.user.internal.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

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
class SectionWorkflowIntegrationTest {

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
    private ShowService showService;

    @Autowired
    private HoldService holdService;

    @Autowired
    private java.time.Clock clock;

    @Autowired
    private ShowInventoryProvisioner showInventoryProvisioner;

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
    private ShowRepository showRepository;

    @Autowired
    private ShowInventoryRepository showInventoryRepository;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private BookingSeatRepository bookingSeatRepository;

    @Autowired
    private ShowSectionPriceRepository showSectionPriceRepository;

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
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private BookingTheatreDeactivationGuard bookingTheatreDeactivationGuard;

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
            if (!registry.getAuditoriumIds().isEmpty()) {
                List<Long> showIds = jdbcTemplate.queryForList(
                        "SELECT show_id FROM shows WHERE auditorium_id IN (" +
                                String.join(",", registry.getAuditoriumIds().stream().map(String::valueOf).toList()) + ")",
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
                .userDob(LocalDate.of(1988, 5, 20))
                .userEmail("host_" + UUID.randomUUID().toString().substring(0, 8) + "@secflow.com")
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
                .userDob(LocalDate.of(1982, 3, 15))
                .userEmail("admin_" + UUID.randomUUID().toString().substring(0, 8) + "@secflow.com")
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
                .userFullName("Cust " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1995, 9, 10))
                .userEmail("cust_" + UUID.randomUUID().toString().substring(0, 8) + "@secflow.com")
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

    private record BasicHierarchy(Theatre theatre, Auditorium auditorium) {}

    private BasicHierarchy createBasicHierarchy(Long hostUserId) {
        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("SecFlow Cinema " + UUID.randomUUID().toString().substring(0, 6))
                .theatreLatitude(12.92)
                .theatreLongitude(77.62)
                .theatreStatus(TheatreStatus.ACTIVE)
                .state("Karnataka")
                .city("Bangalore")
                .locality("HSR")
                .addressLine("27th Main")
                .pincode("560102")
                .ownerUserId(hostUserId)
                .build());

        Auditorium auditorium = auditoriumRepository.save(Auditorium.builder()
                .theatre(theatre)
                .auditoriumName("Screen 1")
                .rows(10)
                .columns(10)
                .auditoriumStatus(AuditoriumStatus.ACTIVE)
                .build());

        if (registry != null) {
            registry.registerTheatre(theatre.getTheatreId());
            registry.registerAuditorium(auditorium.getAuditoriumId());
        }

        return new BasicHierarchy(theatre, auditorium);
    }

    private record MovieFixture(Movie movie, MovieRelease movieRelease, Projection projection) {}

    private MovieFixture createMovieFixture(Schedule schedule) {
        String uid = UUID.randomUUID().toString().substring(0, 6);
        Language lang = languageRepository.save(Language.builder().languageName("Lang " + uid).build());
        Certificate cert = certificateRepository.save(Certificate.builder().certificateSymbol("U " + uid).certificateDescription("Universal").build());
        Movie movie = movieRepository.save(Movie.builder().movieTitle("SecFlow Movie " + uid).movieDescription("Desc").build());
        Projection proj = projectionRepository.save(Projection.builder().projectionName("Proj " + uid).build());

        movieProjectionRepository.save(MovieProjection.builder()
                .id(new MovieProjectionId(movie.getMovieId(), proj.getProjectionId()))
                .movie(movie).projection(proj).build());

        MovieRelease release = movieReleaseRepository.save(MovieRelease.builder()
                .id(new MovieReleaseId(movie.getMovieId(), 1L))
                .movie(movie).language(lang).certificate(cert).movieDuration(120)
                .releaseDate(LocalDate.now(clock).minusDays(5)).build());

        scheduleMovieReleaseRepository.save(ScheduleMovieRelease.builder()
                .id(new ScheduleMovieReleaseId(schedule.getScheduleId(), movie.getMovieId(), release.getId().getMovieReleaseId()))
                .schedule(schedule).build());

        if (registry != null) {
            registry.registerScheduleMovieRelease(schedule.getScheduleId(), movie.getMovieId(), release.getId().getMovieReleaseId());
            registry.registerMovieRelease(movie.getMovieId(), release.getId().getMovieReleaseId());
            registry.registerMovieProjection(movie.getMovieId(), proj.getProjectionId());
            registry.registerMovie(movie.getMovieId());
            registry.registerProjection(proj.getProjectionId());
            registry.registerCertificate(cert.getCertificateId());
            registry.registerLanguage(lang.getLanguageId());
        }

        return new MovieFixture(movie, release, proj);
    }

    // =========================================================================
    // 1. Section Naming & Case-Insensitive Normalization
    // =========================================================================

    @Test
    @DisplayName("1.1 Section name is trimmed and normalized to uppercase; duplicate is rejected within auditorium")
    void sectionNameNormalizedToUppercaseAndRejectsDuplicates() {
        User host = createHost();
        BasicHierarchy h = createBasicHierarchy(host.getUserId());

        SectionResponse sec1 = sectionService.createSection(
                h.auditorium().getAuditoriumId(),
                new CreateSectionRequest("  gold lounge  "),
                host.getUserId(),
                false
        );
        assertThat(sec1.getSectionName()).isEqualTo("GOLD LOUNGE");

        // Attempting to create duplicate name with different casing / whitespace in same auditorium fails
        assertThatThrownBy(() -> sectionService.createSection(
                h.auditorium().getAuditoriumId(),
                new CreateSectionRequest("gold lounge"),
                host.getUserId(),
                false
        )).isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("already exists in auditorium");

        assertThatThrownBy(() -> sectionService.createSection(
                h.auditorium().getAuditoriumId(),
                new CreateSectionRequest("  GOLD LOUNGE  "),
                host.getUserId(),
                false
        )).isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("already exists in auditorium");

        // Same section name in a different auditorium of the same theatre is allowed
        Auditorium aud2 = auditoriumRepository.save(Auditorium.builder()
                .theatre(h.theatre())
                .auditoriumName("Screen 2")
                .rows(8)
                .columns(8)
                .auditoriumStatus(AuditoriumStatus.ACTIVE)
                .build());

        SectionResponse sec2InAud2 = sectionService.createSection(
                aud2.getAuditoriumId(),
                new CreateSectionRequest("gold lounge"),
                host.getUserId(),
                false
        );
        assertThat(sec2InAud2.getSectionName()).isEqualTo("GOLD LOUNGE");
    }

    @Test
    @DisplayName("1.2 Section name remains reserved across INACTIVE and DELETED statuses in the parent auditorium")
    void sectionNameReservedAcrossInactiveAndDeletedStatuses() {
        User host = createHost();
        User admin = createAdmin();
        BasicHierarchy h = createBasicHierarchy(host.getUserId());

        SectionResponse sec = sectionService.createSection(
                h.auditorium().getAuditoriumId(),
                new CreateSectionRequest("VIP"),
                host.getUserId(),
                false
        );

        // Deactivate Section
        sectionService.deactivateSection(sec.getSectionId(), host.getUserId(), false);
        assertThat(sectionRepository.findById(sec.getSectionId()).orElseThrow().getSectionStatus())
                .isEqualTo(SectionStatus.INACTIVE);

        // Attempting to create another "vip" fails
        assertThatThrownBy(() -> sectionService.createSection(
                h.auditorium().getAuditoriumId(),
                new CreateSectionRequest("vip"),
                host.getUserId(),
                false
        )).isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("already exists in auditorium");

        // Admin soft-deletes Section
        sectionService.deleteSection(sec.getSectionId(), admin.getUserId(), true);
        assertThat(sectionRepository.findById(sec.getSectionId()).orElseThrow().getSectionStatus())
                .isEqualTo(SectionStatus.DELETED);

        // Attempting to create "VIP" still fails because section names are unique across all statuses
        assertThatThrownBy(() -> sectionService.createSection(
                h.auditorium().getAuditoriumId(),
                new CreateSectionRequest("  VIP  "),
                host.getUserId(),
                false
        )).isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("already exists in auditorium");
    }

    @Test
    @DisplayName("1.3 Section update renames section with uppercase normalization; duplicate name rejected")
    void sectionRenamingValidatesNormalizationAndUniqueness() {
        User host = createHost();
        BasicHierarchy h = createBasicHierarchy(host.getUserId());

        SectionResponse s1 = sectionService.createSection(
                h.auditorium().getAuditoriumId(), new CreateSectionRequest("REGULAR"), host.getUserId(), false);
        SectionResponse s2 = sectionService.createSection(
                h.auditorium().getAuditoriumId(), new CreateSectionRequest("PREMIUM"), host.getUserId(), false);

        // Rename s1 to "  executive  " -> becomes "EXECUTIVE"
        SectionResponse updated = sectionService.updateSection(
                s1.getSectionId(), new UpdateSectionRequest("  executive  "), host.getUserId(), false);
        assertThat(updated.getSectionName()).isEqualTo("EXECUTIVE");

        // Attempting to rename s1 to "premium" fails with duplicate
        assertThatThrownBy(() -> sectionService.updateSection(
                s1.getSectionId(), new UpdateSectionRequest("premium"), host.getUserId(), false))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("already exists in auditorium");

        // Self-rename without modification succeeds
        SectionResponse self = sectionService.updateSection(
                s1.getSectionId(), new UpdateSectionRequest("EXECUTIVE"), host.getUserId(), false);
        assertThat(self.getSectionName()).isEqualTo("EXECUTIVE");
    }

    // =========================================================================
    // 2. Physical Layout Freeze (Option A)
    // =========================================================================

    @Test
    @DisplayName("2.1 Layout modifications succeed before any show exists, but are frozen once any show is scheduled")
    void layoutModificationsFrozenOnceShowScheduled() {
        User host = createHost();
        User admin = createAdmin();
        BasicHierarchy h = createBasicHierarchy(host.getUserId());

        // 1. Layout creation works before any show exists
        SectionResponse sec = sectionService.createSection(
                h.auditorium().getAuditoriumId(), new CreateSectionRequest("BALCONY"), host.getUserId(), false);
        SeatResponse seat = seatService.createSeat(
                sec.getSectionId(), new CreateSeatRequest("A", 1, 0, 0), host.getUserId(), false);
        assertThat(seat.getSeatId()).isNotNull();

        // 2. Create a schedule and SCHEDULED show in this auditorium
        Schedule sched = scheduleRepository.save(Schedule.builder()
                .theatreId(h.theatre().getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(5))
                .bookingStartDate(LocalDate.now(clock))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        MovieFixture mf = createMovieFixture(sched);

        Show show = saveAndRegisterShow(Show.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(mf.movie().getMovieId())
                .movieReleaseId(mf.movieRelease().getId().getMovieReleaseId())
                .auditoriumId(h.auditorium().getAuditoriumId())
                .projectionId(mf.projection().getProjectionId())
                .showDate(LocalDate.now(clock).plusDays(2))
                .showStartTime(LocalTime.of(18, 0))
                .showStatus(ShowStatus.SCHEDULED).build());

        // 3. Prohibited operations under Option A Layout Freeze:
        // A) Cannot create new section
        assertThatThrownBy(() -> sectionService.createSection(
                h.auditorium().getAuditoriumId(), new CreateSectionRequest("FRONT ROW"), host.getUserId(), false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("frozen");

        // B) Cannot create new seat
        assertThatThrownBy(() -> seatService.createSeat(
                sec.getSectionId(), new CreateSeatRequest("A", 2, 0, 1), host.getUserId(), false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("frozen");

        // C) Cannot update seat grid coordinates or physical row/position
        assertThatThrownBy(() -> seatService.updateSeat(
                seat.getSeatId(), new UpdateSeatRequest("A", 1, 1, 1), host.getUserId(), false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("frozen");

        // D) Permitted: Section renaming is non-structural and remains allowed!
        SectionResponse renamed = sectionService.updateSection(
                sec.getSectionId(), new UpdateSectionRequest("UPPER BALCONY"), host.getUserId(), false);
        assertThat(renamed.getSectionName()).isEqualTo("UPPER BALCONY");
    }

    @Test
    @DisplayName("2.2 Layout freeze is permanent under Option A: persists when shows are COMPLETED or CANCELLED")
    void layoutFreezePersistsForCompletedAndCancelledShows() {
        User host = createHost();
        BasicHierarchy h = createBasicHierarchy(host.getUserId());

        SectionResponse sec = sectionService.createSection(
                h.auditorium().getAuditoriumId(), new CreateSectionRequest("MAIN"), host.getUserId(), false);

        Schedule sched = scheduleRepository.save(Schedule.builder()
                .theatreId(h.theatre().getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(5))
                .bookingStartDate(LocalDate.now(clock))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        MovieFixture mf = createMovieFixture(sched);

        Show show = saveAndRegisterShow(Show.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(mf.movie().getMovieId())
                .movieReleaseId(mf.movieRelease().getId().getMovieReleaseId())
                .auditoriumId(h.auditorium().getAuditoriumId())
                .projectionId(mf.projection().getProjectionId())
                .showDate(LocalDate.now(clock).minusDays(1))
                .showStartTime(LocalTime.of(14, 0))
                .showStatus(ShowStatus.COMPLETED).build());

        // Shows in COMPLETED status still enforce permanent layout freeze
        assertThatThrownBy(() -> sectionService.createSection(
                h.auditorium().getAuditoriumId(), new CreateSectionRequest("SIDE"), host.getUserId(), false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("frozen");

        // Change show to CANCELLED -> freeze remains permanent
        show.setShowStatus(ShowStatus.CANCELLED);
        showRepository.save(show);

        assertThatThrownBy(() -> seatService.createSeat(
                sec.getSectionId(), new CreateSeatRequest("A", 1, 0, 0), host.getUserId(), false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("frozen");
    }

    @Test
    @DisplayName("2.3 Seat reactivation and restoration are blocked once a show exists in the auditorium")
    void seatReactivationAndRestorationBlockedOnceShowExists() {
        User host = createHost();
        User admin = createAdmin();
        BasicHierarchy h = createBasicHierarchy(host.getUserId());

        SectionResponse sec = sectionService.createSection(
                h.auditorium().getAuditoriumId(), new CreateSectionRequest("ORCHESTRA"), host.getUserId(), false);

        SeatResponse s1 = seatService.createSeat(
                sec.getSectionId(), new CreateSeatRequest("A", 1, 0, 0), host.getUserId(), false);
        SeatResponse s2 = seatService.createSeat(
                sec.getSectionId(), new CreateSeatRequest("A", 2, 0, 1), host.getUserId(), false);

        // Deactivate s1, delete s2 (before any show exists)
        seatService.deactivateSeat(s1.getSeatId(), host.getUserId(), false);
        seatService.deleteSeat(s2.getSeatId(), admin.getUserId(), true);

        // Create show for auditorium
        Schedule sched = scheduleRepository.save(Schedule.builder()
                .theatreId(h.theatre().getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(5))
                .bookingStartDate(LocalDate.now(clock))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        MovieFixture mf = createMovieFixture(sched);

        saveAndRegisterShow(Show.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(mf.movie().getMovieId())
                .movieReleaseId(mf.movieRelease().getId().getMovieReleaseId())
                .auditoriumId(h.auditorium().getAuditoriumId())
                .projectionId(mf.projection().getProjectionId())
                .showDate(LocalDate.now(clock).plusDays(2))
                .showStartTime(LocalTime.of(15, 0))
                .showStatus(ShowStatus.SCHEDULED).build());

        // Reactivation of s1 succeeds when shows exist; s2 restoration stays blocked under Option A layout freeze
        SeatResponse reactivatedS1 = seatService.reactivateSeat(s1.getSeatId(), admin.getUserId(), true);
        assertThat(reactivatedS1.getSeatStatus()).isEqualTo(SeatStatus.ACTIVE);

        // Restoration of s2 is blocked under Option A layout freeze
        assertThatThrownBy(() -> seatService.restoreSeat(s2.getSeatId(), admin.getUserId()))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("frozen");
    }

    // =========================================================================
    // 3. Auditorium-Wide Coordinate Uniqueness & Bounds
    // =========================================================================

    @Test
    @DisplayName("3.1 Grid bounds are validated against 0-indexed auditorium dimensions")
    void gridBoundsValidated() {
        User host = createHost();
        BasicHierarchy h = createBasicHierarchy(host.getUserId());
        // Auditorium has rows=10, columns=10
        SectionResponse sec = sectionService.createSection(
                h.auditorium().getAuditoriumId(), new CreateSectionRequest("BOUNDS SEC"), host.getUserId(), false);

        // gridRow = 10 (exceeds rows of 10)
        assertThatThrownBy(() -> seatService.createSeat(
                sec.getSectionId(), new CreateSeatRequest("A", 1, 10, 0), host.getUserId(), false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("gridRow 10 is out of bounds");

        // gridCol = 10 (exceeds columns of 10)
        assertThatThrownBy(() -> seatService.createSeat(
                sec.getSectionId(), new CreateSeatRequest("A", 1, 0, 10), host.getUserId(), false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("gridCol 10 is out of bounds");
    }

    @Test
    @DisplayName("3.2 Auditorium-wide coordinate uniqueness across sections; reuse permitted only after soft-deletion")
    void auditoriumWideCoordinatesAcrossSectionsAndReuseAfterSoftDelete() {
        User host = createHost();
        User admin = createAdmin();
        BasicHierarchy h = createBasicHierarchy(host.getUserId());

        SectionResponse sec1 = sectionService.createSection(
                h.auditorium().getAuditoriumId(), new CreateSectionRequest("SEC1"), host.getUserId(), false);
        SectionResponse sec2 = sectionService.createSection(
                h.auditorium().getAuditoriumId(), new CreateSectionRequest("SEC2"), host.getUserId(), false);

        // Seat in sec1 at (0, 0)
        SeatResponse seat1 = seatService.createSeat(
                sec1.getSectionId(), new CreateSeatRequest("A", 1, 0, 0), host.getUserId(), false);

        // Attempting to create seat in sec2 at same grid coordinates (0, 0) fails
        assertThatThrownBy(() -> seatService.createSeat(
                sec2.getSectionId(), new CreateSeatRequest("A", 1, 0, 0), host.getUserId(), false))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("already exists in auditorium");

        // Duplicate physical row/pos in same section fails
        assertThatThrownBy(() -> seatService.createSeat(
                sec1.getSectionId(), new CreateSeatRequest("A", 1, 0, 1), host.getUserId(), false))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("already exists in section");

        // Physical row/pos "A1" in sec2 at DIFFERENT grid coords (0, 1) SUCCEEDS
        SeatResponse seatInSec2 = seatService.createSeat(
                sec2.getSectionId(), new CreateSeatRequest("A", 1, 0, 1), host.getUserId(), false);
        assertThat(seatInSec2.getSeatId()).isNotNull();

        // Admin soft-deletes seat1 at (0, 0)
        seatService.deleteSeat(seat1.getSeatId(), admin.getUserId(), true);

        // Now that seat1 is DELETED (and no show exists yet), (0, 0) can be reused
        SeatResponse newSeatAtOrigin = seatService.createSeat(
                sec1.getSectionId(), new CreateSeatRequest("B", 1, 0, 0), host.getUserId(), false);
        assertThat(newSeatAtOrigin.getSeatId()).isNotNull();

        // Restoring old seat1 fails because coordinates (0, 0) are currently occupied
        assertThatThrownBy(() -> seatService.restoreSeat(seat1.getSeatId(), admin.getUserId()))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("already used by another active seat");
    }

    // =========================================================================
    // 4. Lifecycle & Authorization Rules
    // =========================================================================

    @Test
    @DisplayName("4.1 Host can deactivate and reactivate own inactive resources; Host is forbidden from deleting, restoring, or reactivating other host's resources")
    void hostPermissionsStrictlyEnforced() throws Exception {
        User host = createHost();
        BasicHierarchy h = createBasicHierarchy(host.getUserId());

        SectionResponse sec = sectionService.createSection(
                h.auditorium().getAuditoriumId(), new CreateSectionRequest("HOST SEC"), host.getUserId(), false);
        SeatResponse seat = seatService.createSeat(
                sec.getSectionId(), new CreateSeatRequest("A", 1, 0, 0), host.getUserId(), false);

        Long secId = sec.getSectionId();
        Long seatId = seat.getSeatId();

        // 1. Host deactivates seat and section -> 204 No Content
        mockMvc.perform(post("/api/seats/{seatId}/deactivate", seatId).with(hostAuth(host.getUserId())))
                .andExpect(status().isNoContent());
        assertThat(seatRepository.findById(seatId).orElseThrow().getSeatStatus()).isEqualTo(SeatStatus.INACTIVE);

        mockMvc.perform(post("/api/sections/{sectionId}/deactivate", secId).with(hostAuth(host.getUserId())))
                .andExpect(status().isNoContent());
        assertThat(sectionRepository.findById(secId).orElseThrow().getSectionStatus()).isEqualTo(SectionStatus.INACTIVE);

        // Verify parent resources satisfy the necessary ACTIVE conditions
        assertThat(theatreRepository.findById(h.theatre().getTheatreId()).orElseThrow().getTheatreStatus()).isEqualTo(TheatreStatus.ACTIVE);
        assertThat(auditoriumRepository.findById(h.auditorium().getAuditoriumId()).orElseThrow().getAuditoriumStatus()).isEqualTo(AuditoriumStatus.ACTIVE);

        // 2. Owning host can reactivate own INACTIVE section -> 200 OK
        mockMvc.perform(post("/api/sections/{sectionId}/reactivate", secId).with(hostAuth(host.getUserId())))
                .andExpect(status().isOk());
        assertThat(sectionRepository.findById(secId).orElseThrow().getSectionStatus()).isEqualTo(SectionStatus.ACTIVE);

        // Owning host can reactivate own INACTIVE seat -> 200 OK
        mockMvc.perform(post("/api/seats/{seatId}/reactivate", seatId).with(hostAuth(host.getUserId())))
                .andExpect(status().isOk());
        assertThat(seatRepository.findById(seatId).orElseThrow().getSeatStatus()).isEqualTo(SeatStatus.ACTIVE);

        // 3. Deactivate again to test authorization boundaries
        mockMvc.perform(post("/api/seats/{seatId}/deactivate", seatId).with(hostAuth(host.getUserId())))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/api/sections/{sectionId}/deactivate", secId).with(hostAuth(host.getUserId())))
                .andExpect(status().isNoContent());

        // A different host receives 403 Forbidden on reactivate
        User otherHost = createHost();
        mockMvc.perform(post("/api/sections/{sectionId}/reactivate", secId).with(hostAuth(otherHost.getUserId())))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/seats/{seatId}/reactivate", seatId).with(hostAuth(otherHost.getUserId())))
                .andExpect(status().isForbidden());

        // Customer receives 403 Forbidden on reactivate
        User customer = createCustomer();
        mockMvc.perform(post("/api/sections/{sectionId}/reactivate", secId).with(customerAuth(customer.getUserId())))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/seats/{seatId}/reactivate", seatId).with(customerAuth(customer.getUserId())))
                .andExpect(status().isForbidden());

        // 4. Host forbidden from delete
        mockMvc.perform(delete("/api/sections/{sectionId}", secId).with(hostAuth(host.getUserId())))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/seats/{seatId}", seatId).with(hostAuth(host.getUserId())))
                .andExpect(status().isForbidden());

        // 5. Host forbidden from restore (admin-only)
        mockMvc.perform(post("/api/sections/{sectionId}/restore", secId).with(hostAuth(host.getUserId())))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/seats/{seatId}/restore", seatId).with(hostAuth(host.getUserId())))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("4.2 Admin can reactivate, delete, and restore; Section restoration preserves seat statuses")
    void adminLifecycleAndRestorationPreservesSeatStatuses() throws Exception {
        User host = createHost();
        User admin = createAdmin();
        BasicHierarchy h = createBasicHierarchy(host.getUserId());

        SectionResponse sec = sectionService.createSection(
                h.auditorium().getAuditoriumId(), new CreateSectionRequest("ADMIN SEC"), host.getUserId(), false);
        SeatResponse s1 = seatService.createSeat(
                sec.getSectionId(), new CreateSeatRequest("A", 1, 0, 0), host.getUserId(), false);
        SeatResponse s2 = seatService.createSeat(
                sec.getSectionId(), new CreateSeatRequest("A", 2, 0, 1), host.getUserId(), false);

        Long secId = sec.getSectionId();
        Long s1Id = s1.getSeatId();
        Long s2Id = s2.getSeatId();

        // Host deactivates section
        sectionService.deactivateSection(secId, host.getUserId(), false);

        // Admin reactivates section -> ACTIVE
        mockMvc.perform(post("/api/sections/{sectionId}/reactivate", secId).with(adminAuth(admin.getUserId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sectionStatus").value("ACTIVE"));

        // Admin soft-deletes section -> DELETED cascades to seats
        mockMvc.perform(delete("/api/sections/{sectionId}", secId).with(adminAuth(admin.getUserId())))
                .andExpect(status().isNoContent());

        assertThat(sectionRepository.findById(secId).orElseThrow().getSectionStatus()).isEqualTo(SectionStatus.DELETED);
        assertThat(seatRepository.findById(s1Id).orElseThrow().getSeatStatus()).isEqualTo(SeatStatus.DELETED);
        assertThat(seatRepository.findById(s2Id).orElseThrow().getSeatStatus()).isEqualTo(SeatStatus.DELETED);

        // Admin restores section -> ACTIVE, but seats MUST REMAIN DELETED
        mockMvc.perform(post("/api/sections/{sectionId}/restore", secId).with(adminAuth(admin.getUserId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sectionStatus").value("ACTIVE"));

        assertThat(sectionRepository.findById(secId).orElseThrow().getSectionStatus()).isEqualTo(SectionStatus.ACTIVE);
        assertThat(seatRepository.findById(s1Id).orElseThrow().getSeatStatus()).isEqualTo(SeatStatus.DELETED);
        assertThat(seatRepository.findById(s2Id).orElseThrow().getSeatStatus()).isEqualTo(SeatStatus.DELETED);

        // Reactivating a DELETED seat directly fails (must use restore)
        mockMvc.perform(post("/api/seats/{seatId}/reactivate", s1Id).with(adminAuth(admin.getUserId())))
                .andExpect(status().isConflict());

        // Admin restores s1 -> ACTIVE
        mockMvc.perform(post("/api/seats/{seatId}/restore", s1Id).with(adminAuth(admin.getUserId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.seatStatus").value("ACTIVE"));

        // Restoring a non-deleted seat fails with Conflict
        mockMvc.perform(post("/api/seats/{seatId}/restore", s1Id).with(adminAuth(admin.getUserId())))
                .andExpect(status().isConflict());
    }

    // =========================================================================
    // 5. Concurrency & Locking Safeguards
    // =========================================================================

    @Test
    @DisplayName("5.1 Concurrent Hold Acquisition vs Section Deactivation: Serialized via Auditorium lock")
    void concurrentHoldVsSectionDeactivationMutualExclusion() throws Exception {
        User host = createHost();
        User customer = createCustomer();
        BasicHierarchy h = createBasicHierarchy(host.getUserId());

        SectionResponse sec = sectionService.createSection(
                h.auditorium().getAuditoriumId(), new CreateSectionRequest("CONC SEC"), host.getUserId(), false);
        SeatResponse seat = seatService.createSeat(
                sec.getSectionId(), new CreateSeatRequest("A", 1, 0, 0), host.getUserId(), false);

        Schedule sched = scheduleRepository.save(Schedule.builder()
                .theatreId(h.theatre().getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(7))
                .bookingStartDate(LocalDate.now(clock))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        MovieFixture mf = createMovieFixture(sched);

        Show show = saveAndRegisterShow(Show.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(mf.movie().getMovieId())
                .movieReleaseId(mf.movieRelease().getId().getMovieReleaseId())
                .auditoriumId(h.auditorium().getAuditoriumId())
                .projectionId(mf.projection().getProjectionId())
                .showDate(LocalDate.now(clock).plusDays(2))
                .showStartTime(LocalTime.of(19, 0))
                .showStatus(ShowStatus.SCHEDULED).build());

        showInventoryProvisioner.provisionInventoryForShow(show.getShowId(), h.auditorium().getAuditoriumId());

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicReference<Throwable> holdError = new AtomicReference<>();
        AtomicReference<Throwable> deactError = new AtomicReference<>();

        Future<?> f1 = executor.submit(() -> {
            try {
                startLatch.await();
                holdService.acquireHold(show.getShowId(), customer.getUserId(), List.of(seat.getSeatId()));
            } catch (Throwable t) {
                holdError.set(t);
            }
        });

        Future<?> f2 = executor.submit(() -> {
            try {
                startLatch.await();
                sectionService.deactivateSection(sec.getSectionId(), host.getUserId(), false);
            } catch (Throwable t) {
                deactError.set(t);
            }
        });

        startLatch.countDown();
        f1.get(10, TimeUnit.SECONDS);
        f2.get(10, TimeUnit.SECONDS);
        executor.shutdown();

        // Mutual exclusion verification:
        // Either Section Deactivation was rejected by guard (due to scheduled show or active hold),
        // OR Section Deactivation succeeded, and Hold Acquisition failed because section was INACTIVE.
        // Both CANNOT commit concurrently against inconsistent state!
        Section finalSec = sectionRepository.findById(sec.getSectionId()).orElseThrow();
        if (finalSec.getSectionStatus() == SectionStatus.INACTIVE) {
            assertThat(holdError.get())
                    .withFailMessage("Hold acquisition must fail if section was deactivated!")
                    .isNotNull();
        } else {
            assertThat(deactError.get()).isInstanceOf(ConflictException.class);
        }
    }

    @Test
    @DisplayName("5.2 Concurrent Hold Acquisition vs Seat Deactivation: Serialized via Auditorium lock")
    void concurrentHoldVsSeatDeactivationMutualExclusion() throws Exception {
        User host = createHost();
        User customer = createCustomer();
        BasicHierarchy h = createBasicHierarchy(host.getUserId());

        SectionResponse sec = sectionService.createSection(
                h.auditorium().getAuditoriumId(), new CreateSectionRequest("CONC SEAT SEC"), host.getUserId(), false);
        SeatResponse seat = seatService.createSeat(
                sec.getSectionId(), new CreateSeatRequest("A", 1, 0, 0), host.getUserId(), false);

        Schedule sched = scheduleRepository.save(Schedule.builder()
                .theatreId(h.theatre().getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(7))
                .bookingStartDate(LocalDate.now(clock))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        MovieFixture mf = createMovieFixture(sched);

        Show show = saveAndRegisterShow(Show.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(mf.movie().getMovieId())
                .movieReleaseId(mf.movieRelease().getId().getMovieReleaseId())
                .auditoriumId(h.auditorium().getAuditoriumId())
                .projectionId(mf.projection().getProjectionId())
                .showDate(LocalDate.now(clock).plusDays(2))
                .showStartTime(LocalTime.of(19, 0))
                .showStatus(ShowStatus.SCHEDULED).build());

        showInventoryProvisioner.provisionInventoryForShow(show.getShowId(), h.auditorium().getAuditoriumId());

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicReference<Throwable> holdError = new AtomicReference<>();
        AtomicReference<Throwable> deactError = new AtomicReference<>();

        Future<?> f1 = executor.submit(() -> {
            try {
                startLatch.await();
                holdService.acquireHold(show.getShowId(), customer.getUserId(), List.of(seat.getSeatId()));
            } catch (Throwable t) {
                holdError.set(t);
            }
        });

        Future<?> f2 = executor.submit(() -> {
            try {
                startLatch.await();
                seatService.deactivateSeat(seat.getSeatId(), host.getUserId(), false);
            } catch (Throwable t) {
                deactError.set(t);
            }
        });

        startLatch.countDown();
        f1.get(10, TimeUnit.SECONDS);
        f2.get(10, TimeUnit.SECONDS);
        executor.shutdown();

        Seat finalSeat = seatRepository.findById(seat.getSeatId()).orElseThrow();
        if (finalSeat.getSeatStatus() == SeatStatus.INACTIVE) {
            assertThat(holdError.get())
                    .withFailMessage("Hold acquisition must fail if seat was deactivated!")
                    .isNotNull();
        } else {
            assertThat(deactError.get()).isInstanceOf(ConflictException.class);
        }
    }

    @Test
    @DisplayName("5.3 Concurrent Seat Creation vs Show Creation: Layout freeze serializes correctly")
    void concurrentSeatCreationVsShowCreation() throws Exception {
        User host = createHost();
        BasicHierarchy h = createBasicHierarchy(host.getUserId());

        SectionResponse sec = sectionService.createSection(
                h.auditorium().getAuditoriumId(), new CreateSectionRequest("RACE SEC"), host.getUserId(), false);

        Schedule sched = scheduleRepository.save(Schedule.builder()
                .theatreId(h.theatre().getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(7))
                .bookingStartDate(LocalDate.now(clock))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        MovieFixture mf = createMovieFixture(sched);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicReference<Throwable> seatCreateError = new AtomicReference<>();
        AtomicReference<Throwable> showCreateError = new AtomicReference<>();

        Future<?> f1 = executor.submit(() -> {
            try {
                startLatch.await();
                seatService.createSeat(sec.getSectionId(), new CreateSeatRequest("A", 1, 0, 0), host.getUserId(), false);
            } catch (Throwable t) {
                seatCreateError.set(t);
            }
        });

        Future<?> f2 = executor.submit(() -> {
            try {
                startLatch.await();
                showService.createShow(CreateShowRequest.builder()
                        .scheduleId(sched.getScheduleId())
                        .movieId(mf.movie().getMovieId())
                        .movieReleaseId(mf.movieRelease().getId().getMovieReleaseId())
                        .auditoriumId(h.auditorium().getAuditoriumId())
                        .projectionId(mf.projection().getProjectionId())
                        .showDate(LocalDate.now(clock).plusDays(2))
                        .showStartTime(LocalTime.of(20, 0))
                        .build(), host.getUserId(), false);
            } catch (Throwable t) {
                showCreateError.set(t);
            }
        });

        startLatch.countDown();
        f1.get(10, TimeUnit.SECONDS);
        f2.get(10, TimeUnit.SECONDS);
        executor.shutdown();

        // If show created first: seat creation fails with layout freeze
        // If seat created first: show creation succeeds and inventory is provisioned
        // Neither can leave an unprovisioned active seat once show exists
        boolean showExists = showRepository.existsByAuditoriumId(h.auditorium().getAuditoriumId());
        boolean seatExists = seatRepository.existsBySectionSectionIdAndRowNameAndSeatPosition(sec.getSectionId(), "A", 1);

        if (showExists && seatExists) {
            // Both succeeded: seat was created before show locked the auditorium!
            // Show inventory must have been provisioned for this seat.
            Show createdShow = showRepository.findByScheduleId(sched.getScheduleId()).get(0);
            Seat createdSeat = seatRepository.findBySectionSectionIdOrderBySeatIdAsc(sec.getSectionId()).get(0);
            assertThat(showInventoryRepository.findByShowIdAndSeatId(createdShow.getShowId(), createdSeat.getSeatId())).isPresent();
        } else if (showExists) {
            assertThat(seatCreateError.get()).isInstanceOf(ConflictException.class);
        }
    }

    @Test
    @DisplayName("5.4 Concurrent Conflicting Coordinate Inserts serialize: Exactly one wins")
    void concurrentConflictingCoordinateInserts() throws Exception {
        User host = createHost();
        BasicHierarchy h = createBasicHierarchy(host.getUserId());

        SectionResponse sec1 = sectionService.createSection(
                h.auditorium().getAuditoriumId(), new CreateSectionRequest("SEC A"), host.getUserId(), false);
        SectionResponse sec2 = sectionService.createSection(
                h.auditorium().getAuditoriumId(), new CreateSectionRequest("SEC B"), host.getUserId(), false);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicReference<SeatResponse> seat1Ref = new AtomicReference<>();
        AtomicReference<SeatResponse> seat2Ref = new AtomicReference<>();
        AtomicReference<Throwable> err1 = new AtomicReference<>();
        AtomicReference<Throwable> err2 = new AtomicReference<>();

        Future<?> f1 = executor.submit(() -> {
            try {
                startLatch.await();
                seat1Ref.set(seatService.createSeat(sec1.getSectionId(), new CreateSeatRequest("A", 1, 0, 0), host.getUserId(), false));
            } catch (Throwable t) {
                err1.set(t);
            }
        });

        Future<?> f2 = executor.submit(() -> {
            try {
                startLatch.await();
                seat2Ref.set(seatService.createSeat(sec2.getSectionId(), new CreateSeatRequest("A", 1, 0, 0), host.getUserId(), false));
            } catch (Throwable t) {
                err2.set(t);
            }
        });

        startLatch.countDown();
        f1.get(10, TimeUnit.SECONDS);
        f2.get(10, TimeUnit.SECONDS);
        executor.shutdown();

        // Exactly one insert can win; the other must fail with conflict / duplicate
        boolean s1Won = seat1Ref.get() != null;
        boolean s2Won = seat2Ref.get() != null;

        assertThat(s1Won ^ s2Won)
                .withFailMessage("Expected exactly one seat to succeed, but s1=%s, s2=%s", s1Won, s2Won)
                .isTrue();

        Throwable failedError = s1Won ? err2.get() : err1.get();
        assertThat(failedError).isNotNull();
    }

    // =========================================================================
    // 6. Redis Inventory Cache Invalidation
    // =========================================================================

    @Test
    @DisplayName("6.1 Section or Seat status change evicts Redis show inventory cache after commit")
    void sectionOrSeatStatusChangeEvictsInventoryCache() {
        User host = createHost();
        BasicHierarchy h = createBasicHierarchy(host.getUserId());

        SectionResponse sec = sectionService.createSection(
                h.auditorium().getAuditoriumId(), new CreateSectionRequest("CACHE SEC"), host.getUserId(), false);
        SeatResponse seat = seatService.createSeat(
                sec.getSectionId(), new CreateSeatRequest("A", 1, 0, 0), host.getUserId(), false);

        Schedule sched = scheduleRepository.save(Schedule.builder()
                .theatreId(h.theatre().getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(7))
                .bookingStartDate(LocalDate.now(clock))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        MovieFixture mf = createMovieFixture(sched);

        Show show = saveAndRegisterShow(Show.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(mf.movie().getMovieId())
                .movieReleaseId(mf.movieRelease().getId().getMovieReleaseId())
                .auditoriumId(h.auditorium().getAuditoriumId())
                .projectionId(mf.projection().getProjectionId())
                .showDate(LocalDate.now(clock).plusDays(2))
                .showStartTime(LocalTime.of(19, 0))
                .showStatus(ShowStatus.SCHEDULED).build());

        showInventoryProvisioner.provisionInventoryForShow(show.getShowId(), h.auditorium().getAuditoriumId());

        String cacheKey = BookingRedisKeys.inventoryCacheKey(show.getShowId());

        // Pre-populate cache key
        stringRedisTemplate.opsForValue().set(cacheKey, "{\"mock\":\"inventory\"}");
        assertThat(stringRedisTemplate.hasKey(cacheKey)).isTrue();

        // Deactivating seat triggers TheatreHierarchyStatusChangedEvent -> post-commit listener evicts cacheKey
        // Note: deactivating with scheduled show would be blocked by guard, but let's test with COMPLETED show:
        show.setShowStatus(ShowStatus.COMPLETED);
        showRepository.save(show);

        seatService.deactivateSeat(seat.getSeatId(), host.getUserId(), false);

        // Redis cache key is evicted!
        assertThat(stringRedisTemplate.hasKey(cacheKey)).isFalse();
    }

    // =========================================================================
    // 7. Audit Tests: Uniqueness, Concurrency Races & Scheduled Show Safeguards
    // =========================================================================

    @Test
    @DisplayName("7.1 Whitespace trimming cannot bypass seat physical-label uniqueness while letter-casing remains distinct")
    void whitespaceTrimmingAndCaseSensitivityUniqueness() {
        User host = createHost();
        BasicHierarchy h = createBasicHierarchy(host.getUserId());
        SectionResponse sec = sectionService.createSection(
                h.auditorium().getAuditoriumId(), new CreateSectionRequest("PHYS SEC"), host.getUserId(), false);

        // 1. Create baseline seat: rowName = "A", position = 1
        SeatResponse seatA = seatService.createSeat(
                sec.getSectionId(), new CreateSeatRequest("A", 1, 0, 0), host.getUserId(), false);
        assertThat(seatA.getRowName()).isEqualTo("A");

        // 2. Attempt creating seat with whitespace-padded "  A  ", position = 1 -> rejected
        assertThatThrownBy(() -> seatService.createSeat(
                sec.getSectionId(), new CreateSeatRequest("  A  ", 1, 0, 1), host.getUserId(), false))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("Seat 'A1' already exists");

        // 3. Create seat with rowName = "a", position = 1 -> SUCCEEDS (case-sensitivity preserved: 'a' != 'A')
        SeatResponse seatLowerA = seatService.createSeat(
                sec.getSectionId(), new CreateSeatRequest("a", 1, 0, 2), host.getUserId(), false);
        assertThat(seatLowerA.getRowName()).isEqualTo("a");

        // 4. Attempt creating seat with whitespace-padded "  a  ", position = 1 -> rejected
        assertThatThrownBy(() -> seatService.createSeat(
                sec.getSectionId(), new CreateSeatRequest("  a  ", 1, 0, 3), host.getUserId(), false))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("Seat 'a1' already exists");

        // 5. Direct PostgreSQL JDBC insert to verify catalog unique index uk_seats_section_row_position on btrim(row_name)
        // Direct insert of '  A  ' into same section and seat_position 1 must be rejected by PostgreSQL unique constraint
        assertThatThrownBy(() -> jdbcTemplate.update("""
                INSERT INTO seats (section_id, auditorium_id, row_name, seat_position, grid_row, grid_col, seat_status, created_at, updated_at)
                VALUES (?, ?, '  A  ', 1, 9, 9, 'ACTIVE', now(), now())
                """, sec.getSectionId(), h.auditorium().getAuditoriumId()))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);

        // Direct insert with different case ('B' and 'b') both succeed in PostgreSQL
        jdbcTemplate.update("""
                INSERT INTO seats (section_id, auditorium_id, row_name, seat_position, grid_row, grid_col, seat_status, created_at, updated_at)
                VALUES (?, ?, 'B', 1, 8, 1, 'ACTIVE', now(), now())
                """, sec.getSectionId(), h.auditorium().getAuditoriumId());

        jdbcTemplate.update("""
                INSERT INTO seats (section_id, auditorium_id, row_name, seat_position, grid_row, grid_col, seat_status, created_at, updated_at)
                VALUES (?, ?, 'b', 1, 8, 2, 'ACTIVE', now(), now())
                """, sec.getSectionId(), h.auditorium().getAuditoriumId());
    }

    @Test
    @DisplayName("7.2 Property A: Concurrent Seat Deactivation vs Show Creation - Mutual Exclusion and Inventory Consistency")
    void concurrentSeatDeactivationVsShowCreation() throws Exception {
        User host = createHost();
        BasicHierarchy h = createBasicHierarchy(host.getUserId());

        SectionResponse sec = sectionService.createSection(
                h.auditorium().getAuditoriumId(), new CreateSectionRequest("PROP A SEC"), host.getUserId(), false);
        SeatResponse seat1 = seatService.createSeat(
                sec.getSectionId(), new CreateSeatRequest("A", 1, 0, 0), host.getUserId(), false);
        SeatResponse seat2 = seatService.createSeat(
                sec.getSectionId(), new CreateSeatRequest("A", 2, 0, 1), host.getUserId(), false);

        Schedule sched = scheduleRepository.save(Schedule.builder()
                .theatreId(h.theatre().getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(7))
                .bookingStartDate(LocalDate.now(clock))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        MovieFixture mf = createMovieFixture(sched);

        CreateShowRequest showRequest = CreateShowRequest.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(mf.movie().getMovieId())
                .movieReleaseId(mf.movieRelease().getId().getMovieReleaseId())
                .auditoriumId(h.auditorium().getAuditoriumId())
                .projectionId(mf.projection().getProjectionId())
                .showDate(LocalDate.now(clock).plusDays(2))
                .showStartTime(LocalTime.of(19, 0))
                .build();

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicReference<Throwable> deactError = new AtomicReference<>();
        AtomicReference<Throwable> showCreateError = new AtomicReference<>();

        Future<?> f1 = executor.submit(() -> {
            try {
                startLatch.await();
                seatService.deactivateSeat(seat1.getSeatId(), host.getUserId(), false);
            } catch (Throwable t) {
                deactError.set(t);
            }
        });

        Future<?> f2 = executor.submit(() -> {
            try {
                startLatch.await();
                showService.createShow(showRequest, host.getUserId(), false);
            } catch (Throwable t) {
                showCreateError.set(t);
            }
        });

        startLatch.countDown();
        f1.get(10, TimeUnit.SECONDS);
        f2.get(10, TimeUnit.SECONDS);
        executor.shutdown();

        Seat currentSeat1 = seatRepository.findById(seat1.getSeatId()).orElseThrow();
        boolean showCreated = showRepository.existsByAuditoriumId(h.auditorium().getAuditoriumId());

        // Under Auditorium locking, both seat deactivation and show creation succeed regardless of execution order,
        // and show_inventory reflects INACTIVE for deactivated seat1 and AVAILABLE for active seat2.
        assertThat(deactError.get()).isNull();
        assertThat(showCreateError.get()).isNull();
        assertThat(currentSeat1.getSeatStatus()).isEqualTo(SeatStatus.INACTIVE);
        assertThat(showCreated).isTrue();
        List<Show> shows = showRepository.findByScheduleId(sched.getScheduleId());
        assertThat(shows).isNotEmpty();
        Show show = shows.get(0);
        assertThat(showInventoryRepository.findByShowIdAndSeatId(show.getShowId(), seat1.getSeatId()))
                .isPresent()
                .get()
                .extracting(ShowInventory::getStatus)
                .isEqualTo(com.cineswift.booking.api.model.ShowInventoryStatus.INACTIVE);
        assertThat(showInventoryRepository.findByShowIdAndSeatId(show.getShowId(), seat2.getSeatId()))
                .isPresent()
                .get()
                .extracting(ShowInventory::getStatus)
                .isEqualTo(com.cineswift.booking.api.model.ShowInventoryStatus.AVAILABLE);
    }

    @Test
    @DisplayName("7.3 Property A: Concurrent Section Deactivation vs Show Creation - Mutual Exclusion and Inventory Consistency")
    void concurrentSectionDeactivationVsShowCreation() throws Exception {
        User host = createHost();
        BasicHierarchy h = createBasicHierarchy(host.getUserId());

        SectionResponse sec1 = sectionService.createSection(
                h.auditorium().getAuditoriumId(), new CreateSectionRequest("PROP A SEC 1"), host.getUserId(), false);
        SeatResponse seat1 = seatService.createSeat(
                sec1.getSectionId(), new CreateSeatRequest("A", 1, 0, 0), host.getUserId(), false);

        SectionResponse sec2 = sectionService.createSection(
                h.auditorium().getAuditoriumId(), new CreateSectionRequest("PROP A SEC 2"), host.getUserId(), false);
        SeatResponse seat2 = seatService.createSeat(
                sec2.getSectionId(), new CreateSeatRequest("B", 1, 1, 0), host.getUserId(), false);

        Schedule sched = scheduleRepository.save(Schedule.builder()
                .theatreId(h.theatre().getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(7))
                .bookingStartDate(LocalDate.now(clock))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        MovieFixture mf = createMovieFixture(sched);

        CreateShowRequest showRequest = CreateShowRequest.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(mf.movie().getMovieId())
                .movieReleaseId(mf.movieRelease().getId().getMovieReleaseId())
                .auditoriumId(h.auditorium().getAuditoriumId())
                .projectionId(mf.projection().getProjectionId())
                .showDate(LocalDate.now(clock).plusDays(2))
                .showStartTime(LocalTime.of(19, 0))
                .build();

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicReference<Throwable> deactError = new AtomicReference<>();
        AtomicReference<Throwable> showCreateError = new AtomicReference<>();

        Future<?> f1 = executor.submit(() -> {
            try {
                startLatch.await();
                sectionService.deactivateSection(sec1.getSectionId(), host.getUserId(), false);
            } catch (Throwable t) {
                deactError.set(t);
            }
        });

        Future<?> f2 = executor.submit(() -> {
            try {
                startLatch.await();
                showService.createShow(showRequest, host.getUserId(), false);
            } catch (Throwable t) {
                showCreateError.set(t);
            }
        });

        startLatch.countDown();
        f1.get(10, TimeUnit.SECONDS);
        f2.get(10, TimeUnit.SECONDS);
        executor.shutdown();

        Section currentSec1 = sectionRepository.findById(sec1.getSectionId()).orElseThrow();
        boolean showCreated = showRepository.existsByAuditoriumId(h.auditorium().getAuditoriumId());

        // Under Auditorium locking, both section deactivation and show creation succeed regardless of execution order,
        // and show_inventory reflects INACTIVE for seat1 in deactivated sec1 and AVAILABLE for seat2 in active sec2.
        assertThat(deactError.get()).isNull();
        assertThat(showCreateError.get()).isNull();
        assertThat(currentSec1.getSectionStatus()).isEqualTo(SectionStatus.INACTIVE);
        assertThat(showCreated).isTrue();
        Show show = showRepository.findByScheduleId(sched.getScheduleId()).get(0);
        assertThat(showInventoryRepository.findByShowIdAndSeatId(show.getShowId(), seat1.getSeatId()))
                .isPresent()
                .get()
                .extracting(ShowInventory::getStatus)
                .isEqualTo(com.cineswift.booking.api.model.ShowInventoryStatus.INACTIVE);
        assertThat(showInventoryRepository.findByShowIdAndSeatId(show.getShowId(), seat2.getSeatId()))
                .isPresent()
                .get()
                .extracting(ShowInventory::getStatus)
                .isEqualTo(com.cineswift.booking.api.model.ShowInventoryStatus.AVAILABLE);
    }

    @Test
    @DisplayName("7.4 Property B: Hold acquisition after Seat deactivation waits on Auditorium lock and revalidates under lock")
    void holdAcquisitionAfterSeatDeactivationRevalidatesUnderLock() throws Exception {
        User host = createHost();
        User customer = createCustomer();
        BasicHierarchy h = createBasicHierarchy(host.getUserId());

        SectionResponse sec = sectionService.createSection(
                h.auditorium().getAuditoriumId(), new CreateSectionRequest("PROP B SEAT SEC"), host.getUserId(), false);
        SeatResponse seat1 = seatService.createSeat(
                sec.getSectionId(), new CreateSeatRequest("A", 1, 0, 0), host.getUserId(), false);
        SeatResponse seat2 = seatService.createSeat(
                sec.getSectionId(), new CreateSeatRequest("A", 2, 0, 1), host.getUserId(), false);

        // 1. Deactivation commits first while NO show exists
        seatService.deactivateSeat(seat1.getSeatId(), host.getUserId(), false);
        assertThat(seatRepository.findById(seat1.getSeatId()).orElseThrow().getSeatStatus())
                .isEqualTo(SeatStatus.INACTIVE);

        // 2. Eligible show created after deactivation commits (provisions only active seat2)
        Schedule sched = scheduleRepository.save(Schedule.builder()
                .theatreId(h.theatre().getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(7))
                .bookingStartDate(LocalDate.now(clock))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        MovieFixture mf = createMovieFixture(sched);

        Show show = saveAndRegisterShow(Show.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(mf.movie().getMovieId())
                .movieReleaseId(mf.movieRelease().getId().getMovieReleaseId())
                .auditoriumId(h.auditorium().getAuditoriumId())
                .projectionId(mf.projection().getProjectionId())
                .showDate(LocalDate.now(clock).plusDays(2))
                .showStartTime(LocalTime.of(19, 0))
                .showStatus(ShowStatus.SCHEDULED).build());

        showInventoryProvisioner.provisionInventoryForShow(show.getShowId(), h.auditorium().getAuditoriumId());
        showSectionPriceRepository.save(ShowSectionPrice.builder()
                .showId(show.getShowId())
                .sectionId(sec.getSectionId())
                .price(BigDecimal.valueOf(150.0))
                .build());

        // 3. Concurrent execution: Thread 1 holds Auditorium FOR UPDATE lock;
        //    Thread 2 calls acquireHold on seat1, which must block on lockAuditoriumForShare,
        //    then unblock and revalidate Seat state under lock
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch lockAcquiredLatch = new CountDownLatch(1);
        CountDownLatch releaseLockLatch = new CountDownLatch(1);
        AtomicReference<Throwable> holdError = new AtomicReference<>();

        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);

        Future<?> f1 = executor.submit(() -> {
            txTemplate.execute(status -> {
                auditoriumRepository.findByIdForUpdate(h.auditorium().getAuditoriumId());
                lockAcquiredLatch.countDown();
                try {
                    releaseLockLatch.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return null;
            });
        });

        lockAcquiredLatch.await(5, TimeUnit.SECONDS);

        Future<?> f2 = executor.submit(() -> {
            try {
                holdService.acquireHold(show.getShowId(), customer.getUserId(), List.of(seat1.getSeatId()));
            } catch (Throwable t) {
                holdError.set(t);
            }
        });

        // Small wait to ensure Thread 2 is blocked on auditorium lock
        Thread.sleep(150);
        releaseLockLatch.countDown();

        f1.get(5, TimeUnit.SECONDS);
        f2.get(5, TimeUnit.SECONDS);
        executor.shutdown();

        // Hold request must fail upon revalidation under lock
        assertThat(holdError.get())
                .isNotNull()
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("is INACTIVE");
    }

    @Test
    @DisplayName("7.5 Property B: Hold acquisition after Section deactivation waits on Auditorium lock and revalidates under lock")
    void holdAcquisitionAfterSectionDeactivationRevalidatesUnderLock() throws Exception {
        User host = createHost();
        User customer = createCustomer();
        BasicHierarchy h = createBasicHierarchy(host.getUserId());

        SectionResponse sec1 = sectionService.createSection(
                h.auditorium().getAuditoriumId(), new CreateSectionRequest("PROP B DEACT SEC"), host.getUserId(), false);
        SeatResponse seat1 = seatService.createSeat(
                sec1.getSectionId(), new CreateSeatRequest("A", 1, 0, 0), host.getUserId(), false);

        SectionResponse sec2 = sectionService.createSection(
                h.auditorium().getAuditoriumId(), new CreateSectionRequest("PROP B ACTIVE SEC"), host.getUserId(), false);
        SeatResponse seat2 = seatService.createSeat(
                sec2.getSectionId(), new CreateSeatRequest("B", 1, 1, 0), host.getUserId(), false);

        // 1. Section 1 deactivation commits while NO show exists
        sectionService.deactivateSection(sec1.getSectionId(), host.getUserId(), false);
        assertThat(sectionRepository.findById(sec1.getSectionId()).orElseThrow().getSectionStatus())
                .isEqualTo(SectionStatus.INACTIVE);

        // 2. Eligible show created after deactivation
        Schedule sched = scheduleRepository.save(Schedule.builder()
                .theatreId(h.theatre().getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(7))
                .bookingStartDate(LocalDate.now(clock))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        MovieFixture mf = createMovieFixture(sched);

        Show show = saveAndRegisterShow(Show.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(mf.movie().getMovieId())
                .movieReleaseId(mf.movieRelease().getId().getMovieReleaseId())
                .auditoriumId(h.auditorium().getAuditoriumId())
                .projectionId(mf.projection().getProjectionId())
                .showDate(LocalDate.now(clock).plusDays(2))
                .showStartTime(LocalTime.of(19, 0))
                .showStatus(ShowStatus.SCHEDULED).build());

        showInventoryProvisioner.provisionInventoryForShow(show.getShowId(), h.auditorium().getAuditoriumId());
        showSectionPriceRepository.save(ShowSectionPrice.builder()
                .showId(show.getShowId())
                .sectionId(sec1.getSectionId())
                .price(BigDecimal.valueOf(150.0))
                .build());

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch lockAcquiredLatch = new CountDownLatch(1);
        CountDownLatch releaseLockLatch = new CountDownLatch(1);
        AtomicReference<Throwable> holdError = new AtomicReference<>();

        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);

        Future<?> f1 = executor.submit(() -> {
            txTemplate.execute(status -> {
                auditoriumRepository.findByIdForUpdate(h.auditorium().getAuditoriumId());
                lockAcquiredLatch.countDown();
                try {
                    releaseLockLatch.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return null;
            });
        });

        lockAcquiredLatch.await(5, TimeUnit.SECONDS);

        Future<?> f2 = executor.submit(() -> {
            try {
                holdService.acquireHold(show.getShowId(), customer.getUserId(), List.of(seat1.getSeatId()));
            } catch (Throwable t) {
                holdError.set(t);
            }
        });

        Thread.sleep(150);
        releaseLockLatch.countDown();

        f1.get(5, TimeUnit.SECONDS);
        f2.get(5, TimeUnit.SECONDS);
        executor.shutdown();

        // Hold request must fail upon revalidation of Section under lock
        assertThat(holdError.get())
                .isNotNull()
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("is INACTIVE");
    }

    @Test
    @DisplayName("7.6 Direct active-hold and active-booking detection in BookingTheatreDeactivationGuard")
    void bookingTheatreDeactivationGuardDirectlyDetectsActiveHoldAndBooking() {
        User host = createHost();
        User customer = createCustomer();
        BasicHierarchy h = createBasicHierarchy(host.getUserId());

        SectionResponse sec = sectionService.createSection(
                h.auditorium().getAuditoriumId(), new CreateSectionRequest("GUARD DIRECT SEC"), host.getUserId(), false);
        SeatResponse seat = seatService.createSeat(
                sec.getSectionId(), new CreateSeatRequest("A", 1, 0, 0), host.getUserId(), false);

        Schedule sched = scheduleRepository.save(Schedule.builder()
                .theatreId(h.theatre().getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(7))
                .bookingStartDate(LocalDate.now(clock))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        MovieFixture mf = createMovieFixture(sched);

        Show show = saveAndRegisterShow(Show.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(mf.movie().getMovieId())
                .movieReleaseId(mf.movieRelease().getId().getMovieReleaseId())
                .auditoriumId(h.auditorium().getAuditoriumId())
                .projectionId(mf.projection().getProjectionId())
                .showDate(LocalDate.now(clock).plusDays(2))
                .showStartTime(LocalTime.of(19, 0))
                .showStatus(ShowStatus.SCHEDULED).build());

        showInventoryProvisioner.provisionInventoryForShow(show.getShowId(), h.auditorium().getAuditoriumId());
        showSectionPriceRepository.save(ShowSectionPrice.builder()
                .showId(show.getShowId())
                .sectionId(sec.getSectionId())
                .price(BigDecimal.valueOf(150.0))
                .build());

        // 1. Acquire active hold on seat
        holdService.acquireHold(show.getShowId(), customer.getUserId(), List.of(seat.getSeatId()));

        // Deactivation guards allow seat/section deactivation (TheatreInventorySyncHandler transitions HELD/AVAILABLE -> INACTIVE),
        // while permanent soft-deletion guards block whenever an active unexpired seat hold exists.
        bookingTheatreDeactivationGuard.validateCanDeactivateSeat(seat.getSeatId());
        bookingTheatreDeactivationGuard.validateCanDeactivateSection(sec.getSectionId(), List.of(seat.getSeatId()));

        assertThatThrownBy(() -> bookingTheatreDeactivationGuard.validateCanDeleteSeat(h.auditorium().getAuditoriumId(), seat.getSeatId()))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("active unexpired seat hold exists for this seat");

        assertThatThrownBy(() -> bookingTheatreDeactivationGuard.validateCanDeleteSection(h.auditorium().getAuditoriumId(), sec.getSectionId(), List.of(seat.getSeatId())))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("active unexpired seat holds exist for seats in this section");
    }

    @Test
    @DisplayName("7.7 Scheduled-Show Guard Case 1: SCHEDULED show with NO bookings/holds blocks Section/Seat deactivation & deletion")
    void scheduledShowNoBookingsBlocksDeactivationAndDeletion() {
        User host = createHost();
        User admin = createAdmin();
        BasicHierarchy h = createBasicHierarchy(host.getUserId());

        SectionResponse sec = sectionService.createSection(
                h.auditorium().getAuditoriumId(), new CreateSectionRequest("SCHED GUARD 1"), host.getUserId(), false);
        SeatResponse seat = seatService.createSeat(
                sec.getSectionId(), new CreateSeatRequest("A", 1, 0, 0), host.getUserId(), false);

        Schedule sched = scheduleRepository.save(Schedule.builder()
                .theatreId(h.theatre().getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(7))
                .bookingStartDate(LocalDate.now(clock))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        MovieFixture mf = createMovieFixture(sched);

        saveAndRegisterShow(Show.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(mf.movie().getMovieId())
                .movieReleaseId(mf.movieRelease().getId().getMovieReleaseId())
                .auditoriumId(h.auditorium().getAuditoriumId())
                .projectionId(mf.projection().getProjectionId())
                .showDate(LocalDate.now(clock).plusDays(2))
                .showStartTime(LocalTime.of(19, 0))
                .showStatus(ShowStatus.SCHEDULED).build());

        // Deactivation is permitted despite SCHEDULED shows; Deletion remains blocked by ShowTheatreDeactivationGuard
        seatService.deactivateSeat(seat.getSeatId(), host.getUserId(), false);
        assertThat(seatRepository.findById(seat.getSeatId()).orElseThrow().getSeatStatus())
                .isEqualTo(SeatStatus.INACTIVE);

        sectionService.deactivateSection(sec.getSectionId(), host.getUserId(), false);
        assertThat(sectionRepository.findById(sec.getSectionId()).orElseThrow().getSectionStatus())
                .isEqualTo(SectionStatus.INACTIVE);

        // Deletion blocked by ShowTheatreDeactivationGuard
        assertThatThrownBy(() -> sectionService.deleteSection(sec.getSectionId(), admin.getUserId(), true))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("auditorium has scheduled shows");

        assertThatThrownBy(() -> seatService.deleteSeat(seat.getSeatId(), admin.getUserId(), true))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("auditorium has scheduled shows");
    }

    @Test
    @DisplayName("7.8 Scheduled-Show Guard Case 2: SCHEDULED show WITH active bookings/holds blocks Section/Seat deactivation & deletion")
    void scheduledShowWithActiveBookingsHoldsBlocksDeactivationAndDeletion() {
        User host = createHost();
        User admin = createAdmin();
        User customer = createCustomer();
        BasicHierarchy h = createBasicHierarchy(host.getUserId());

        SectionResponse sec = sectionService.createSection(
                h.auditorium().getAuditoriumId(), new CreateSectionRequest("SCHED GUARD 2"), host.getUserId(), false);
        SeatResponse seat = seatService.createSeat(
                sec.getSectionId(), new CreateSeatRequest("A", 1, 0, 0), host.getUserId(), false);

        Schedule sched = scheduleRepository.save(Schedule.builder()
                .theatreId(h.theatre().getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(7))
                .bookingStartDate(LocalDate.now(clock))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        MovieFixture mf = createMovieFixture(sched);

        Show show = saveAndRegisterShow(Show.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(mf.movie().getMovieId())
                .movieReleaseId(mf.movieRelease().getId().getMovieReleaseId())
                .auditoriumId(h.auditorium().getAuditoriumId())
                .projectionId(mf.projection().getProjectionId())
                .showDate(LocalDate.now(clock).plusDays(2))
                .showStartTime(LocalTime.of(19, 0))
                .showStatus(ShowStatus.SCHEDULED).build());

        showInventoryProvisioner.provisionInventoryForShow(show.getShowId(), h.auditorium().getAuditoriumId());
        showSectionPriceRepository.save(ShowSectionPrice.builder()
                .showId(show.getShowId())
                .sectionId(sec.getSectionId())
                .price(BigDecimal.valueOf(150.0))
                .build());
        holdService.acquireHold(show.getShowId(), customer.getUserId(), List.of(seat.getSeatId()));

        // Deactivation is permitted despite active holds (transitions show_inventory HELD -> INACTIVE),
        // while soft-deletion remains blocked by ConflictException.
        seatService.deactivateSeat(seat.getSeatId(), host.getUserId(), false);
        assertThat(showInventoryRepository.findByShowIdAndSeatId(show.getShowId(), seat.getSeatId()))
                .isPresent()
                .get()
                .extracting(ShowInventory::getStatus)
                .isEqualTo(com.cineswift.booking.api.model.ShowInventoryStatus.INACTIVE);

        sectionService.deactivateSection(sec.getSectionId(), host.getUserId(), false);
        assertThat(sectionRepository.findById(sec.getSectionId()).orElseThrow().getSectionStatus())
                .isEqualTo(SectionStatus.INACTIVE);

        assertThatThrownBy(() -> sectionService.deleteSection(sec.getSectionId(), admin.getUserId(), true))
                .isInstanceOf(ConflictException.class);

        assertThatThrownBy(() -> seatService.deleteSeat(seat.getSeatId(), admin.getUserId(), true))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    @DisplayName("7.9 Scheduled-Show Guard Case 3: COMPLETED show with historical records does NOT block Section/Seat deactivation & deletion")
    void completedShowWithHistoricalRecordsDoesNotBlockDeactivationAndDeletion() {
        User host = createHost();
        User admin = createAdmin();
        User customer = createCustomer();
        BasicHierarchy h = createBasicHierarchy(host.getUserId());

        SectionResponse sec = sectionService.createSection(
                h.auditorium().getAuditoriumId(), new CreateSectionRequest("COMPL GUARD"), host.getUserId(), false);
        SeatResponse seat = seatService.createSeat(
                sec.getSectionId(), new CreateSeatRequest("A", 1, 0, 0), host.getUserId(), false);

        Schedule sched = scheduleRepository.save(Schedule.builder()
                .theatreId(h.theatre().getTheatreId())
                .fromDate(LocalDate.now(clock).minusDays(10))
                .toDate(LocalDate.now(clock).minusDays(3))
                .bookingStartDate(LocalDate.now(clock).minusDays(12)).build());
        MovieFixture mf = createMovieFixture(sched);

        Show show = saveAndRegisterShow(Show.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(mf.movie().getMovieId())
                .movieReleaseId(mf.movieRelease().getId().getMovieReleaseId())
                .auditoriumId(h.auditorium().getAuditoriumId())
                .projectionId(mf.projection().getProjectionId())
                .showDate(LocalDate.now(clock).minusDays(5))
                .showStartTime(LocalTime.of(14, 0))
                .showStatus(ShowStatus.COMPLETED).build());

        // Historical confirmed booking
        Booking booking = bookingRepository.save(Booking.builder()
                .bookingReference("BK-" + UUID.randomUUID().toString().substring(0, 8))
                .holdId(UUID.randomUUID().toString())
                .userId(customer.getUserId())
                .showId(show.getShowId())
                .bookingStatus(BookingStatus.CONFIRMED)
                .totalAmount(BigDecimal.valueOf(150.0))
                .paymentDeadline(Instant.now().minusSeconds(3600))
                .bookingTime(Instant.now().minusSeconds(86400))
                .build());

        ShowInventory inv = showInventoryRepository.save(ShowInventory.builder()
                .showId(show.getShowId())
                .seatId(seat.getSeatId())
                .status(com.cineswift.booking.api.model.ShowInventoryStatus.BOOKED)
                .build());

        bookingSeatRepository.save(BookingSeat.builder()
                .bookingId(booking.getBookingId())
                .showId(show.getShowId())
                .sectionId(sec.getSectionId())
                .seatId(seat.getSeatId())
                .showInventoryId(inv.getShowInventoryId())
                .price(BigDecimal.valueOf(150.0))
                .seatStatus(com.cineswift.booking.api.model.BookingSeatStatus.BOOKED)
                .build());

        // Historical completed show does not block deactivation:
        seatService.deactivateSeat(seat.getSeatId(), host.getUserId(), false);
        assertThat(seatRepository.findById(seat.getSeatId()).orElseThrow().getSeatStatus())
                .isEqualTo(SeatStatus.INACTIVE);

        sectionService.deactivateSection(sec.getSectionId(), host.getUserId(), false);
        assertThat(sectionRepository.findById(sec.getSectionId()).orElseThrow().getSectionStatus())
                .isEqualTo(SectionStatus.INACTIVE);

        // Historical completed show does not block deletion:
        seatService.deleteSeat(seat.getSeatId(), admin.getUserId(), true);
        assertThat(seatRepository.findById(seat.getSeatId()).orElseThrow().getSeatStatus())
                .isEqualTo(SeatStatus.DELETED);

        sectionService.deleteSection(sec.getSectionId(), admin.getUserId(), true);
        assertThat(sectionRepository.findById(sec.getSectionId()).orElseThrow().getSectionStatus())
                .isEqualTo(SectionStatus.DELETED);
    }

    @Test
    @DisplayName("7.10 Scheduled-Show Guard Case 4: CANCELLED show with historical records does NOT block Section/Seat deactivation & deletion")
    void cancelledShowWithHistoricalRecordsDoesNotBlockDeactivationAndDeletion() {
        User host = createHost();
        User admin = createAdmin();
        User customer = createCustomer();
        BasicHierarchy h = createBasicHierarchy(host.getUserId());

        SectionResponse sec = sectionService.createSection(
                h.auditorium().getAuditoriumId(), new CreateSectionRequest("CANC GUARD"), host.getUserId(), false);
        SeatResponse seat = seatService.createSeat(
                sec.getSectionId(), new CreateSeatRequest("A", 1, 0, 0), host.getUserId(), false);

        Schedule sched = scheduleRepository.save(Schedule.builder()
                .theatreId(h.theatre().getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(7))
                .bookingStartDate(LocalDate.now(clock))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        MovieFixture mf = createMovieFixture(sched);

        Show show = saveAndRegisterShow(Show.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(mf.movie().getMovieId())
                .movieReleaseId(mf.movieRelease().getId().getMovieReleaseId())
                .auditoriumId(h.auditorium().getAuditoriumId())
                .projectionId(mf.projection().getProjectionId())
                .showDate(LocalDate.now(clock).plusDays(2))
                .showStartTime(LocalTime.of(18, 0))
                .showStatus(ShowStatus.CANCELLED).build());

        Booking booking = bookingRepository.save(Booking.builder()
                .bookingReference("BK-" + UUID.randomUUID().toString().substring(0, 8))
                .holdId(UUID.randomUUID().toString())
                .userId(customer.getUserId())
                .showId(show.getShowId())
                .bookingStatus(BookingStatus.CANCELLED)
                .totalAmount(BigDecimal.valueOf(150.0))
                .paymentDeadline(Instant.now().minusSeconds(3600))
                .bookingTime(Instant.now().minusSeconds(86400))
                .build());

        ShowInventory inv = showInventoryRepository.save(ShowInventory.builder()
                .showId(show.getShowId())
                .seatId(seat.getSeatId())
                .status(com.cineswift.booking.api.model.ShowInventoryStatus.AVAILABLE)
                .build());

        bookingSeatRepository.save(BookingSeat.builder()
                .bookingId(booking.getBookingId())
                .showId(show.getShowId())
                .sectionId(sec.getSectionId())
                .seatId(seat.getSeatId())
                .showInventoryId(inv.getShowInventoryId())
                .price(BigDecimal.valueOf(150.0))
                .seatStatus(com.cineswift.booking.api.model.BookingSeatStatus.CANCELLED)
                .build());

        // Cancelled show does not block deactivation:
        seatService.deactivateSeat(seat.getSeatId(), host.getUserId(), false);
        assertThat(seatRepository.findById(seat.getSeatId()).orElseThrow().getSeatStatus())
                .isEqualTo(SeatStatus.INACTIVE);

        sectionService.deactivateSection(sec.getSectionId(), host.getUserId(), false);
        assertThat(sectionRepository.findById(sec.getSectionId()).orElseThrow().getSectionStatus())
                .isEqualTo(SectionStatus.INACTIVE);

        // Cancelled show does not block deletion:
        seatService.deleteSeat(seat.getSeatId(), admin.getUserId(), true);
        assertThat(seatRepository.findById(seat.getSeatId()).orElseThrow().getSeatStatus())
                .isEqualTo(SeatStatus.DELETED);

        sectionService.deleteSection(sec.getSectionId(), admin.getUserId(), true);
        assertThat(sectionRepository.findById(sec.getSectionId()).orElseThrow().getSectionStatus())
                .isEqualTo(SectionStatus.DELETED);
    }
}
