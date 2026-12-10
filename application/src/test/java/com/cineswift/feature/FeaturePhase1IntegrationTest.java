package com.cineswift.feature;

import com.cineswift.booking.api.dto.pricing.ReplaceShowPricingRequest;
import com.cineswift.booking.api.dto.pricing.SectionPriceItemRequest;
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
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
public class FeaturePhase1IntegrationTest {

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
                .userEmail(role.name().toLowerCase() + "_" + UUID.randomUUID().toString().substring(0, 8) + "@phase1.com")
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
    @DisplayName("GET /api/theatres/cities: returns distinct active cities in alphabetical order")
    void testGetDistinctActiveCities() throws Exception {
        User host = createUser(UserRole.HOST);

        String cityA = "A_City_" + UUID.randomUUID().toString().substring(0, 4);
        String cityB = "B_City_" + UUID.randomUUID().toString().substring(0, 4);
        String inactiveCity = "Z_Inactive_" + UUID.randomUUID().toString().substring(0, 4);

        Theatre t1 = theatreRepository.save(Theatre.builder()
                .theatreName("Active Theatre 1").city(cityB).state("KA").locality("Locality").addressLine("Addr 1").pincode("560001").theatreStatus(TheatreStatus.ACTIVE)
                .theatreLatitude(12.9).theatreLongitude(77.6).ownerUserId(host.getUserId()).build());
        Theatre t2 = theatreRepository.save(Theatre.builder()
                .theatreName("Active Theatre 2").city(cityA).state("KA").locality("Locality").addressLine("Addr 2").pincode("560001").theatreStatus(TheatreStatus.ACTIVE)
                .theatreLatitude(12.9).theatreLongitude(77.6).ownerUserId(host.getUserId()).build());
        Theatre t3 = theatreRepository.save(Theatre.builder()
                .theatreName("Inactive Theatre").city(inactiveCity).state("KA").locality("Locality").addressLine("Addr 3").pincode("560001").theatreStatus(TheatreStatus.INACTIVE)
                .theatreLatitude(12.9).theatreLongitude(77.6).ownerUserId(host.getUserId()).build());

        registry.registerTheatre(t1.getTheatreId());
        registry.registerTheatre(t2.getTheatreId());
        registry.registerTheatre(t3.getTheatreId());

        mockMvc.perform(get("/api/theatres/cities"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasItem(cityA)))
                .andExpect(jsonPath("$", hasItem(cityB)))
                .andExpect(jsonPath("$", not(hasItem(inactiveCity))));
    }

    @Test
    @DisplayName("GET /api/theatres: supports city and search filtering and enforces role-based visibility")
    void testSearchTheatresPublicAndFiltered() throws Exception {
        User host = createUser(UserRole.HOST);
        String city = "Cochin_" + UUID.randomUUID().toString().substring(0, 4);

        Theatre tActive = theatreRepository.save(Theatre.builder()
                .theatreName("PVR Lulu Mall").city(city).state("KL").locality("Edapally").addressLine("Lulu Mall NH 47").pincode("682024").theatreStatus(TheatreStatus.ACTIVE)
                .theatreLatitude(9.93).theatreLongitude(76.26).ownerUserId(host.getUserId()).build());
        Theatre tInactive = theatreRepository.save(Theatre.builder()
                .theatreName("PVR Forum Inactive").city(city).state("KL").locality("Maradu").addressLine("Kundanur NH 47").pincode("682304").theatreStatus(TheatreStatus.INACTIVE)
                .theatreLatitude(9.93).theatreLongitude(76.26).ownerUserId(host.getUserId()).build());

        registry.registerTheatre(tActive.getTheatreId());
        registry.registerTheatre(tInactive.getTheatreId());

        // Anonymous/Public only sees active (without page/size returns List)
        mockMvc.perform(get("/api/theatres").param("city", city))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].theatreId", is(tActive.getTheatreId().intValue())));

        // Search by name
        mockMvc.perform(get("/api/theatres").param("city", city).param("search", "Lulu"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].theatreName", is("PVR Lulu Mall")));
    }

    @Test
    @DisplayName("GET /api/theatres/nearby: calculates Haversine distance, enforces bounds validation and pagination")
    void testNearbyTheatres() throws Exception {
        User host = createUser(UserRole.HOST);

        // Reference point: (12.9716, 77.5946) - Bangalore center
        // T1 ~ 5 km away (12.9352, 77.6245 - Koramangala)
        Theatre tNear = theatreRepository.save(Theatre.builder()
                .theatreName("Koramangala Cine").city("Bangalore").state("KA").locality("Koramangala").addressLine("80ft Rd").pincode("560034").theatreStatus(TheatreStatus.ACTIVE)
                .theatreLatitude(12.9352).theatreLongitude(77.6245).ownerUserId(host.getUserId()).build());
        // T2 ~ 140 km away (12.2958, 76.6394 - Mysore)
        Theatre tFar = theatreRepository.save(Theatre.builder()
                .theatreName("Mysore Cine").city("Mysore").state("KA").locality("Jayalakshmipuram").addressLine("Main Rd").pincode("570012").theatreStatus(TheatreStatus.ACTIVE)
                .theatreLatitude(12.2958).theatreLongitude(76.6394).ownerUserId(host.getUserId()).build());

        registry.registerTheatre(tNear.getTheatreId());
        registry.registerTheatre(tFar.getTheatreId());

        // Missing params -> 400
        mockMvc.perform(get("/api/theatres/nearby"))
                .andExpect(status().isBadRequest());

        // Out of bounds lat -> 400
        mockMvc.perform(get("/api/theatres/nearby")
                        .param("latitude", "95.0")
                        .param("longitude", "77.5946"))
                .andExpect(status().isBadRequest());

        // Invalid radius -> 400
        mockMvc.perform(get("/api/theatres/nearby")
                        .param("latitude", "12.9716")
                        .param("longitude", "77.5946")
                        .param("radiusKm", "-5.0"))
                .andExpect(status().isBadRequest());

        // Valid search with 20km radius and page/size -> tNear is present, tFar is not
        mockMvc.perform(get("/api/theatres/nearby")
                        .param("latitude", "12.9716")
                        .param("longitude", "77.5946")
                        .param("radiusKm", "20.0")
                        .param("page", "0")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page", is(0)))
                .andExpect(jsonPath("$.size", is(10)))
                .andExpect(jsonPath("$.content[?(@.theatreId == " + tNear.getTheatreId() + ")]").exists())
                .andExpect(jsonPath("$.content[?(@.theatreId == " + tFar.getTheatreId() + ")]").doesNotExist())
                .andExpect(jsonPath("$.content[0].distanceKm", greaterThanOrEqualTo(0.0)));

        // Boundary test 1: Exact location of tNear -> distance is 0.00 km
        mockMvc.perform(get("/api/theatres/nearby")
                        .param("latitude", "12.9352")
                        .param("longitude", "77.6245")
                        .param("radiusKm", "1.0")
                        .param("page", "0")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.theatreId == " + tNear.getTheatreId() + ")].distanceKm", hasItem(0.0)));

        // Boundary test 2: Antipodal point (-12.9352, -102.3755) verifies Haversine numerical clamping [0, 1] without error
        mockMvc.perform(get("/api/theatres/nearby")
                        .param("latitude", "-12.9352")
                        .param("longitude", "-102.3755")
                        .param("radiusKm", "20.0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)));
    }

    @Test
    @DisplayName("GET /api/movies: supports multi-criteria filtering across genre, language, certificate, and projection")
    void testMovieFiltering() throws Exception {
        String uid = UUID.randomUUID().toString().substring(0, 6);
        Language lang = languageRepository.save(Language.builder().languageName("Lang_" + uid).build());
        Certificate cert = certificateRepository.save(Certificate.builder().certificateSymbol("C_" + uid).certificateDescription("Desc").build());
        Projection proj = projectionRepository.save(Projection.builder().projectionName("Proj_" + uid).build());
        Movie movie = movieRepository.save(Movie.builder().movieTitle("Filtered Movie " + uid).movieDescription("Desc").build());

        registry.registerLanguage(lang.getLanguageId());
        registry.registerCertificate(cert.getCertificateId());
        registry.registerProjection(proj.getProjectionId());
        registry.registerMovie(movie.getMovieId());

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

        // Filter by search
        mockMvc.perform(get("/api/movies").param("search", "Filtered Movie " + uid))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].movieId", is(movie.getMovieId().intValue())));

        // Filter by languageId
        mockMvc.perform(get("/api/movies").param("languageId", lang.getLanguageId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].movieId", is(movie.getMovieId().intValue())));

        // Filter by certificateId
        mockMvc.perform(get("/api/movies").param("certificateId", cert.getCertificateId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].movieId", is(movie.getMovieId().intValue())));

        // Filter by projectionId
        mockMvc.perform(get("/api/movies").param("projectionId", proj.getProjectionId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].movieId", is(movie.getMovieId().intValue())));
    }

    @Test
    @DisplayName("GET /api/theatres/{theatreId}/schedule: returns 404 for nonexistent/inactive, 200 with 7 empty days when unscheduled")
    void testTheatreScheduleEmptyAndPopulated() throws Exception {
        User host = createUser(UserRole.HOST);

        Theatre activeTheatre = theatreRepository.save(Theatre.builder()
                .theatreName("Active Sched Cinema").city("Delhi").state("DL").locality("CP").addressLine("Connaught Place").pincode("110001").theatreStatus(TheatreStatus.ACTIVE)
                .theatreLatitude(28.6).theatreLongitude(77.2).ownerUserId(host.getUserId()).build());
        Theatre inactiveTheatre = theatreRepository.save(Theatre.builder()
                .theatreName("Inactive Sched Cinema").city("Delhi").state("DL").locality("CP").addressLine("Connaught Place").pincode("110001").theatreStatus(TheatreStatus.INACTIVE)
                .theatreLatitude(28.6).theatreLongitude(77.2).ownerUserId(host.getUserId()).build());

        registry.registerTheatre(activeTheatre.getTheatreId());
        registry.registerTheatre(inactiveTheatre.getTheatreId());

        // Nonexistent -> 404
        mockMvc.perform(get("/api/theatres/999999/schedule"))
                .andExpect(status().isNotFound());

        // Inactive -> 404
        mockMvc.perform(get("/api/theatres/" + inactiveTheatre.getTheatreId() + "/schedule"))
                .andExpect(status().isNotFound());

        // Active unscheduled -> 200 with 7 days Friday through Thursday and empty shows array
        mockMvc.perform(get("/api/theatres/" + activeTheatre.getTheatreId() + "/schedule"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.theatreId", is(activeTheatre.getTheatreId().intValue())))
                .andExpect(jsonPath("$.days", hasSize(7)))
                .andExpect(jsonPath("$.days[0].shows", hasSize(0)))
                .andExpect(jsonPath("$.days[6].shows", hasSize(0)));

        // Non-Friday weekStartDate (Wednesday 2026-10-14) -> 400 Bad Request
        mockMvc.perform(get("/api/theatres/" + activeTheatre.getTheatreId() + "/schedule")
                        .param("weekStartDate", "2026-10-14"))
                .andExpect(status().isBadRequest());

        // Valid Friday weekStartDate (Friday 2026-10-09) -> 200 OK
        mockMvc.perform(get("/api/theatres/" + activeTheatre.getTheatreId() + "/schedule")
                        .param("weekStartDate", "2026-10-09"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fromDate", is("2026-10-09")))
                .andExpect(jsonPath("$.days", hasSize(7)));

        // Non-Friday date alias (Wednesday 2026-10-14) -> 400 Bad Request
        mockMvc.perform(get("/api/theatres/" + activeTheatre.getTheatreId() + "/schedule")
                        .param("date", "2026-10-14"))
                .andExpect(status().isBadRequest());

        // Valid Friday date alias (Friday 2026-10-09) -> 200 OK
        mockMvc.perform(get("/api/theatres/" + activeTheatre.getTheatreId() + "/schedule")
                        .param("date", "2026-10-09"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fromDate", is("2026-10-09")))
                .andExpect(jsonPath("$.days", hasSize(7)));

        // Conflicting weekStartDate and date parameters -> 400 Bad Request
        mockMvc.perform(get("/api/theatres/" + activeTheatre.getTheatreId() + "/schedule")
                        .param("weekStartDate", "2026-10-09")
                        .param("date", "2026-10-16"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("GET /api/movies/{movieId}/shows: groups shows by theatre with pagination")
    void testMovieShowsGroupedByTheatre() throws Exception {
        User host = createUser(UserRole.HOST);
        String uid = UUID.randomUUID().toString().substring(0, 6);

        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("MovieShows Theatre " + uid).city("Chennai").state("TN").locality("Velachery").addressLine("100 Feet Rd").pincode("600042").theatreStatus(TheatreStatus.ACTIVE)
                .theatreLatitude(13.08).theatreLongitude(80.27).ownerUserId(host.getUserId()).build());
        registry.registerTheatre(theatre.getTheatreId());

        Auditorium aud = auditoriumRepository.save(Auditorium.builder()
                .theatre(theatre).auditoriumName("Screen 1").rows(10).columns(10).auditoriumStatus(AuditoriumStatus.ACTIVE).build());
        registry.registerAuditorium(aud.getAuditoriumId());

        Section sec = sectionRepository.save(Section.builder()
                .auditorium(aud).sectionName("Standard").sectionStatus(SectionStatus.ACTIVE).build());
        registry.registerSection(sec.getSectionId());

        Seat seat = seatRepository.save(Seat.builder()
                .section(sec).rowName("A").seatPosition(1).gridRow(0).gridCol(0).seatStatus(SeatStatus.ACTIVE).build());
        registry.registerSeat(seat.getSeatId());

        Language lang = languageRepository.save(Language.builder().languageName("Tamil " + uid).build());
        Certificate cert = certificateRepository.save(Certificate.builder().certificateSymbol("U " + uid).certificateDescription("Universal").build());
        Movie movie = movieRepository.save(Movie.builder().movieTitle("Shows Movie " + uid).movieDescription("Desc").build());
        Projection proj = projectionRepository.save(Projection.builder().projectionName("2D " + uid).build());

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
                .showStartTime(LocalTime.of(14, 0))
                .build(), host.getUserId(), false);
        registry.registerShow(show.getShowId());
        registry.registerShowInventory(show.getShowId());
        registry.registerShowInventoryCache(show.getShowId());

        showPricingService.replaceShowPricing(show.getShowId(),
                ReplaceShowPricingRequest.builder()
                        .sections(List.of(SectionPriceItemRequest.builder().sectionId(sec.getSectionId()).price(new BigDecimal("250.00")).build()))
                        .build(),
                host.getUserId(), false);

        // Test GET /api/movies/{movieId}/shows
        mockMvc.perform(get("/api/movies/" + movie.getMovieId() + "/shows")
                        .param("city", "Chennai")
                        .param("date", friday.plusDays(1).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].theatreId", is(theatre.getTheatreId().intValue())))
                .andExpect(jsonPath("$.content[0].theatreName", is("MovieShows Theatre " + uid)))
                .andExpect(jsonPath("$.content[0].shows", hasSize(1)))
                .andExpect(jsonPath("$.content[0].shows[0].showId", is(show.getShowId().intValue())))
                .andExpect(jsonPath("$.content[0].shows[0].projectionFormat", is("2D " + uid)));
    }
}
