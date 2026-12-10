package com.cineswift.schedule;

import com.cineswift.movie.internal.model.Certificate;
import com.cineswift.movie.internal.model.Language;
import com.cineswift.movie.internal.model.Movie;
import com.cineswift.movie.internal.model.MovieRelease;
import com.cineswift.movie.internal.model.MovieReleaseId;
import com.cineswift.movie.internal.repository.CertificateRepository;
import com.cineswift.movie.internal.repository.LanguageRepository;
import com.cineswift.movie.internal.repository.MovieReleaseRepository;
import com.cineswift.movie.internal.repository.MovieRepository;
import com.cineswift.schedule.api.model.ScheduleStatus;
import com.cineswift.schedule.internal.model.Schedule;
import com.cineswift.schedule.internal.repository.ScheduleMovieReleaseRepository;
import com.cineswift.schedule.internal.repository.ScheduleRepository;
import com.cineswift.theatre.api.model.TheatreStatus;
import com.cineswift.theatre.internal.model.Theatre;
import com.cineswift.theatre.internal.repository.TheatreRepository;
import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
import com.cineswift.user.internal.model.User;
import com.cineswift.user.internal.repository.UserRepository;
import com.cineswift.test.util.TestFixtureRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ScheduleIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TheatreRepository theatreRepository;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private LanguageRepository languageRepository;

    @Autowired
    private CertificateRepository certificateRepository;

    @Autowired
    private MovieReleaseRepository movieReleaseRepository;

    @Autowired
    private ScheduleRepository scheduleRepository;

    @Autowired
    private java.time.Clock clock;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();
    }

    @AfterEach
    void tearDown() {
        if (registry != null) {
            registry.cleanUp();
        }
    }

    private RequestPostProcessor adminAuth(Long userId) {
        return jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))
                .jwt(j -> j.subject(userId.toString()).claim("role", "ADMIN"));
    }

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

    private Long extractId(String response, String field) {
        Matcher m = Pattern.compile("\"" + field + "\"\\s*:\\s*(\\d+)").matcher(response);
        if (m.find()) {
            return Long.parseLong(m.group(1));
        }
        throw new IllegalStateException("Field " + field + " not found in: " + response);
    }

    @Test
    @DisplayName("Complete Schedule lifecycle via REST APIs")
    void scheduleLifecycle() throws Exception {
        User host = userRepository.save(User.builder()
                .userFullName("Schedule Host")
                .userDob(LocalDate.of(1990, 1, 1))
                .userEmail("sched_host_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com")
                .passwordHash("hash")
                .userRole(UserRole.HOST)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(host.getUserId());

        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Schedule Cinema " + UUID.randomUUID().toString().substring(0, 6))
                .theatreLatitude(12.9)
                .theatreLongitude(77.6)
                .theatreStatus(TheatreStatus.ACTIVE)
                .state("Karnataka")
                .city("Bangalore")
                .locality("Indiranagar")
                .addressLine("100ft road")
                .pincode("560038")
                .ownerUserId(host.getUserId())
                .build());
        registry.registerTheatre(theatre.getTheatreId());

        Movie movie = movieRepository.save(Movie.builder()
                .movieTitle("Schedule Movie " + UUID.randomUUID().toString().substring(0, 6))
                .build());
        registry.registerMovie(movie.getMovieId());

        Language lang = languageRepository.save(Language.builder()
                .languageName("SchedLang " + UUID.randomUUID().toString().substring(0, 6))
                .build());
        registry.registerLanguage(lang.getLanguageId());

        Certificate cert = certificateRepository.save(Certificate.builder()
                .certificateSymbol("SC" + UUID.randomUUID().toString().substring(0, 4))
                .build());
        registry.registerCertificate(cert.getCertificateId());

        MovieRelease release = movieReleaseRepository.save(MovieRelease.builder()
                .id(new MovieReleaseId(movie.getMovieId(), 1L))
                .movie(movie)
                .language(lang)
                .certificate(cert)
                .movieDuration(130)
                .releaseDate(LocalDate.now(clock))
                .build());
        registry.registerMovieRelease(movie.getMovieId(), 1L);

        LocalDate friday = LocalDate.of(2026, 10, 16);
        LocalDate thursday = LocalDate.of(2026, 10, 22);
        LocalDate bookingStart = LocalDate.of(2026, 10, 12);

        String schedulePayload = String.format("""
                {
                    "theatreId": %d,
                    "fromDate": "%s",
                    "toDate": "%s",
                    "bookingStartDate": "%s"
                }
                """, theatre.getTheatreId(), friday, thursday, bookingStart);

        // 1. Create Schedule as HOST
        MvcResult scheduleResult = mockMvc.perform(post("/api/schedules")
                        .with(hostAuth(host.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(schedulePayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.scheduleId").isNumber())
                .andExpect(jsonPath("$.scheduleStatus").value("DRAFT"))
                .andReturn();

        Long scheduleId = extractId(scheduleResult.getResponse().getContentAsString(), "scheduleId");
        registry.registerSchedule(scheduleId);

        // 2. Add Movie Release to Schedule as HOST
        String addReleasePayload = String.format("""
                {
                    "movieId": %d,
                    "movieReleaseId": %d
                }
                """, movie.getMovieId(), release.getId().getMovieReleaseId());

        mockMvc.perform(post("/api/schedules/" + scheduleId + "/movie-releases")
                        .with(hostAuth(host.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(addReleasePayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.movieId").value(movie.getMovieId()))
                .andExpect(jsonPath("$.movieReleaseId").value(1));

        // 3. Query DRAFT Schedule: CUSTOMER receives 404; owning HOST receives 200
        mockMvc.perform(get("/api/schedules/" + scheduleId)
                        .with(customerAuth(999L)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/schedules/" + scheduleId + "/movie-releases")
                        .with(customerAuth(999L)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/schedules/" + scheduleId)
                        .with(hostAuth(host.getUserId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scheduleId").value(scheduleId))
                .andExpect(jsonPath("$.theatreId").value(theatre.getTheatreId()))
                .andExpect(jsonPath("$.scheduleStatus").value("DRAFT"));

        // 4. Remove Movie Release from Schedule as HOST
        mockMvc.perform(delete("/api/schedules/" + scheduleId + "/movie-releases/" + movie.getMovieId() + "/" + release.getId().getMovieReleaseId())
                        .with(hostAuth(host.getUserId())))
                .andExpect(status().isNoContent());

        // 5. Delete Schedule as HOST
        mockMvc.perform(delete("/api/schedules/" + scheduleId)
                        .with(hostAuth(host.getUserId())))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("Customer attempting to create schedule receives 403 Forbidden")
    void customerCannotCreateSchedule() throws Exception {
        String payload = """
                {
                    "theatreId": 1,
                    "fromDate": "2026-10-16",
                    "toDate": "2026-10-22",
                    "bookingStartDate": "2026-10-12"
                }
                """;

        mockMvc.perform(post("/api/schedules")
                        .with(customerAuth(999L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("EXPIRED schedule is terminal and read-only: updates, deletions, associations, and reactivation are rejected")
    void expiredScheduleIsTerminalAndReadOnly() throws Exception {
        User host = userRepository.save(User.builder()
                .userFullName("Expired Sched Host")
                .userDob(LocalDate.of(1988, 2, 2))
                .userEmail("expired_host_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com")
                .passwordHash("hash")
                .userRole(UserRole.HOST)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(host.getUserId());

        User admin = userRepository.save(User.builder()
                .userFullName("Expired Sched Admin")
                .userDob(LocalDate.of(1984, 4, 4))
                .userEmail("expired_admin_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com")
                .passwordHash("hash")
                .userRole(UserRole.ADMIN)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(admin.getUserId());

        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Expired Theatre " + UUID.randomUUID().toString().substring(0, 6))
                .theatreLatitude(12.9)
                .theatreLongitude(77.6)
                .theatreStatus(TheatreStatus.ACTIVE)
                .state("Karnataka")
                .city("Bangalore")
                .locality("Koramangala")
                .addressLine("80ft road")
                .pincode("560034")
                .ownerUserId(host.getUserId())
                .build());
        registry.registerTheatre(theatre.getTheatreId());

        Movie movie = movieRepository.save(Movie.builder()
                .movieTitle("Expired Movie " + UUID.randomUUID().toString().substring(0, 6))
                .build());
        registry.registerMovie(movie.getMovieId());

        Language lang = languageRepository.save(Language.builder()
                .languageName("ExpLang " + UUID.randomUUID().toString().substring(0, 6))
                .build());
        registry.registerLanguage(lang.getLanguageId());

        Certificate cert = certificateRepository.save(Certificate.builder()
                .certificateSymbol("EC" + UUID.randomUUID().toString().substring(0, 4))
                .build());
        registry.registerCertificate(cert.getCertificateId());

        MovieRelease release = movieReleaseRepository.save(MovieRelease.builder()
                .id(new MovieReleaseId(movie.getMovieId(), 1L))
                .movie(movie)
                .language(lang)
                .certificate(cert)
                .movieDuration(120)
                .releaseDate(LocalDate.now(clock))
                .build());
        registry.registerMovieRelease(movie.getMovieId(), 1L);

        LocalDate friday = LocalDate.of(2026, 11, 6);
        LocalDate thursday = LocalDate.of(2026, 11, 12);
        LocalDate bookingStart = LocalDate.of(2026, 11, 2);

        // Create initial schedule directly in EXPIRED status
        Schedule schedule = scheduleRepository.save(Schedule.builder()
                .theatreId(theatre.getTheatreId())
                .fromDate(friday)
                .toDate(thursday)
                .bookingStartDate(bookingStart)
                .scheduleStatus(ScheduleStatus.EXPIRED)
                .build());
        registry.registerSchedule(schedule.getScheduleId());
        Long scheduleId = schedule.getScheduleId();

        // 1. Reading an EXPIRED schedule: CUSTOMER receives 404; owning HOST receives 200
        mockMvc.perform(get("/api/schedules/" + scheduleId)
                        .with(customerAuth(999L)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/schedules/" + scheduleId)
                        .with(hostAuth(host.getUserId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scheduleId").value(scheduleId))
                .andExpect(jsonPath("$.scheduleStatus").value("EXPIRED"));

        // 2. Reading movie releases for EXPIRED schedule: CUSTOMER receives 404; owning HOST receives 200
        mockMvc.perform(get("/api/schedules/" + scheduleId + "/movie-releases")
                        .with(customerAuth(999L)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/schedules/" + scheduleId + "/movie-releases")
                        .with(hostAuth(host.getUserId())))
                .andExpect(status().isOk());

        // 3. HOST updating dates on EXPIRED schedule is rejected (409 Conflict)
        String updateDatesPayload = String.format("""
                {
                    "fromDate": "%s",
                    "toDate": "%s"
                }
                """, friday.plusWeeks(1), thursday.plusWeeks(1));

        mockMvc.perform(put("/api/schedules/" + scheduleId)
                        .with(hostAuth(host.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateDatesPayload))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Cannot modify an EXPIRED schedule")));

        // 4. HOST updating status on EXPIRED schedule is rejected (409 Conflict)
        String updateStatusPayload = """
                {
                    "scheduleStatus": "ACTIVE"
                }
                """;

        mockMvc.perform(put("/api/schedules/" + scheduleId)
                        .with(hostAuth(host.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateStatusPayload))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Cannot modify an EXPIRED schedule")));

        // 5. ADMIN updating EXPIRED schedule is rejected (409 Conflict)
        mockMvc.perform(put("/api/schedules/" + scheduleId)
                        .with(adminAuth(admin.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateStatusPayload))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Cannot modify an EXPIRED schedule")));

        // 6. Adding movie release to EXPIRED schedule is rejected (409 Conflict)
        String addReleasePayload = String.format("""
                {
                    "movieId": %d,
                    "movieReleaseId": %d
                }
                """, movie.getMovieId(), release.getId().getMovieReleaseId());

        mockMvc.perform(post("/api/schedules/" + scheduleId + "/movie-releases")
                        .with(hostAuth(host.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(addReleasePayload))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Cannot add movie release to an EXPIRED schedule")));

        // 7. Removing movie release from EXPIRED schedule is rejected (409 Conflict)
        mockMvc.perform(delete("/api/schedules/" + scheduleId + "/movie-releases/" + movie.getMovieId() + "/" + release.getId().getMovieReleaseId())
                        .with(hostAuth(host.getUserId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Cannot remove movie release from an EXPIRED schedule")));

        // 8. Deleting EXPIRED schedule as HOST is rejected (409 Conflict)
        mockMvc.perform(delete("/api/schedules/" + scheduleId)
                        .with(hostAuth(host.getUserId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Cannot delete an EXPIRED schedule")));

        // 9. Deleting EXPIRED schedule as ADMIN is rejected (409 Conflict)
        mockMvc.perform(delete("/api/schedules/" + scheduleId)
                        .with(adminAuth(admin.getUserId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Cannot delete an EXPIRED schedule")));

        // 10. Reactivating EXPIRED schedule as HOST is rejected (409 Conflict)
        mockMvc.perform(post("/api/schedules/" + scheduleId + "/reactivate")
                        .with(hostAuth(host.getUserId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Cannot reactivate an EXPIRED schedule")));

        // 11. Reactivating EXPIRED schedule as ADMIN is rejected (409 Conflict)
        mockMvc.perform(post("/api/schedules/" + scheduleId + "/reactivate")
                        .with(adminAuth(admin.getUserId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Cannot reactivate an EXPIRED schedule")));

        // 12. Verify EXPIRED schedule record remains untouched
        Schedule verified = scheduleRepository.findById(scheduleId).orElseThrow();
        assertThat(verified.getScheduleStatus()).isEqualTo(ScheduleStatus.EXPIRED);
        assertThat(verified.getFromDate()).isEqualTo(friday);
        assertThat(verified.getToDate()).isEqualTo(thursday);
    }
}
