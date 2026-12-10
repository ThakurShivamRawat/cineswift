package com.cineswift.movie;

import com.cineswift.movie.api.model.LanguageStatus;
import com.cineswift.movie.api.model.MovieReleaseStatus;
import com.cineswift.movie.api.model.MovieStatus;
import com.cineswift.movie.internal.model.Certificate;
import com.cineswift.movie.internal.model.Language;
import com.cineswift.movie.internal.model.Movie;
import com.cineswift.movie.internal.model.MovieRelease;
import com.cineswift.movie.internal.model.MovieReleaseId;
import com.cineswift.movie.internal.repository.CertificateRepository;
import com.cineswift.movie.internal.repository.LanguageRepository;
import com.cineswift.movie.internal.repository.MovieReleaseRepository;
import com.cineswift.movie.internal.repository.MovieRepository;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class MovieReleaseLanguageIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private MovieReleaseRepository movieReleaseRepository;

    @Autowired
    private LanguageRepository languageRepository;

    @Autowired
    private CertificateRepository certificateRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;

    private User adminUser;
    private User customerUser;
    private User hostUser;
    private Movie testMovie;
    private Certificate testCertificate;

    private Language saveLanguage(String name, LanguageStatus status) {
        Language l = languageRepository.save(Language.builder()
                .languageName(name)
                .languageStatus(status)
                .build());
        if (registry != null) {
            registry.registerLanguage(l.getLanguageId());
        }
        return l;
    }

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();

        adminUser = userRepository.save(User.builder()
                .userFullName("Admin " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1985, 5, 20))
                .userEmail("admin_" + UUID.randomUUID().toString().substring(0, 8) + "@movlang.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.ADMIN)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(adminUser.getUserId());

        customerUser = userRepository.save(User.builder()
                .userFullName("Cust " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1995, 8, 15))
                .userEmail("cust_" + UUID.randomUUID().toString().substring(0, 8) + "@movlang.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(customerUser.getUserId());

        hostUser = userRepository.save(User.builder()
                .userFullName("Host " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1990, 4, 10))
                .userEmail("host_" + UUID.randomUUID().toString().substring(0, 8) + "@movlang.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.HOST)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(hostUser.getUserId());

        testMovie = movieRepository.save(Movie.builder()
                .movieTitle("Movie " + UUID.randomUUID().toString().substring(0, 6))
                .movieStatus(MovieStatus.ACTIVE)
                .build());
        registry.registerMovie(testMovie.getMovieId());

        testCertificate = certificateRepository.save(Certificate.builder()
                .certificateSymbol("U_" + UUID.randomUUID().toString().substring(0, 5))
                .build());
        registry.registerCertificate(testCertificate.getCertificateId());
    }

    @AfterEach
    void tearDown() {
        if (registry != null) {
            registry.cleanUp();
        }
    }

    private RequestPostProcessor adminAuth() {
        return jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))
                .jwt(j -> j.subject(adminUser.getUserId().toString()).claim("role", "ADMIN"));
    }

    private RequestPostProcessor customerAuth() {
        return jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                .jwt(j -> j.subject(customerUser.getUserId().toString()).claim("role", "CUSTOMER"));
    }

    private RequestPostProcessor hostAuth() {
        return jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_HOST"))
                .jwt(j -> j.subject(hostUser.getUserId().toString()).claim("role", "HOST"));
    }

    @Test
    @DisplayName("Admin cannot create release with inactive language (409 Conflict)")
    void adminCreateReleaseWithInactiveLanguageRejected() throws Exception {
        Language inactiveLang = saveLanguage("OldLang_" + UUID.randomUUID().toString().substring(0, 5), LanguageStatus.INACTIVE);

        String json = String.format("""
                {
                    "languageId": %d,
                    "certificateId": %d,
                    "movieDuration": 120,
                    "releaseDate": "%s"
                }
                """, inactiveLang.getLanguageId(), testCertificate.getCertificateId(), LocalDate.now());

        mockMvc.perform(post("/api/movies/{id}/releases", testMovie.getMovieId()).with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Admin can create release with active language and sees full language details")
    void adminCreateReleaseWithActiveLanguageSucceeds() throws Exception {
        Language activeLang = saveLanguage("ActLang_" + UUID.randomUUID().toString().substring(0, 5), LanguageStatus.ACTIVE);

        String json = String.format("""
                {
                    "languageId": %d,
                    "certificateId": %d,
                    "movieDuration": 130,
                    "releaseDate": "%s"
                }
                """, activeLang.getLanguageId(), testCertificate.getCertificateId(), LocalDate.now());

        mockMvc.perform(post("/api/movies/{id}/releases", testMovie.getMovieId()).with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.language.languageId").value(activeLang.getLanguageId().intValue()))
                .andExpect(jsonPath("$.language.languageName").value(activeLang.getLanguageName()))
                .andExpect(jsonPath("$.language.languageStatus").value("ACTIVE"));
    }

    @Test
    @DisplayName("Admin updating release can retain existing inactive language, but cannot newly link different inactive language")
    void adminUpdateReleaseLanguageRules() throws Exception {
        Language inactive1 = saveLanguage("Inact1_" + UUID.randomUUID().toString().substring(0, 5), LanguageStatus.INACTIVE);

        Language inactive2 = saveLanguage("Inact2_" + UUID.randomUUID().toString().substring(0, 5), LanguageStatus.INACTIVE);

        // Release created with inactive1 directly in repository
        MovieRelease release = movieReleaseRepository.save(MovieRelease.builder()
                .id(new MovieReleaseId(testMovie.getMovieId(), 1L))
                .movie(testMovie)
                .language(inactive1)
                .certificate(testCertificate)
                .releaseStatus(MovieReleaseStatus.ACTIVE)
                .movieDuration(100)
                .releaseDate(LocalDate.now())
                .build());

        // Update retaining inactive1 -> succeeds 200 OK
        String jsonSame = String.format("""
                {
                    "languageId": %d,
                    "releaseDate": "%s"
                }
                """, inactive1.getLanguageId(), LocalDate.now().plusDays(1));

        mockMvc.perform(put("/api/movies/{movieId}/releases/{releaseId}", testMovie.getMovieId(), release.getId().getMovieReleaseId()).with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonSame))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.language.languageId").value(inactive1.getLanguageId().intValue()))
                .andExpect(jsonPath("$.language.languageStatus").value("INACTIVE"));

        // Update assigning inactive2 (newly linked) -> rejected 409 Conflict
        String jsonNewInactive = String.format("""
                {
                    "languageId": %d
                }
                """, inactive2.getLanguageId());

        mockMvc.perform(put("/api/movies/{movieId}/releases/{releaseId}", testMovie.getMovieId(), release.getId().getMovieReleaseId()).with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonNewInactive))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Customers and Hosts cannot create or update releases (403 Forbidden)")
    void customerAndHostMutationForbidden() throws Exception {
        Language activeLang = saveLanguage("Lang_" + UUID.randomUUID().toString().substring(0, 5), LanguageStatus.ACTIVE);

        String json = String.format("""
                {
                    "languageId": %d,
                    "certificateId": %d,
                    "movieDuration": 110,
                    "releaseDate": "%s"
                }
                """, activeLang.getLanguageId(), testCertificate.getCertificateId(), LocalDate.now());

        // Customer POST -> 403
        mockMvc.perform(post("/api/movies/{id}/releases", testMovie.getMovieId()).with(customerAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isForbidden());

        // Host POST -> 403
        mockMvc.perform(post("/api/movies/{id}/releases", testMovie.getMovieId()).with(hostAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isForbidden());

        // Unauthenticated POST -> 401
        mockMvc.perform(post("/api/movies/{id}/releases", testMovie.getMovieId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isUnauthorized());

        // Customer PUT -> 403
        mockMvc.perform(put("/api/movies/{movieId}/releases/1", testMovie.getMovieId()).with(customerAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Customer and Host GET release detail omits language if INACTIVE, includes if ACTIVE")
    void customerAndHostGetReleaseDetailSanitization() throws Exception {
        Language inactiveLang = saveLanguage("InactLang_" + UUID.randomUUID().toString().substring(0, 5), LanguageStatus.INACTIVE);

        Language activeLang = saveLanguage("ActLang_" + UUID.randomUUID().toString().substring(0, 5), LanguageStatus.ACTIVE);

        MovieRelease releaseInactive = movieReleaseRepository.save(MovieRelease.builder()
                .id(new MovieReleaseId(testMovie.getMovieId(), 1L))
                .movie(testMovie)
                .language(inactiveLang)
                .certificate(testCertificate)
                .releaseStatus(MovieReleaseStatus.ACTIVE)
                .movieDuration(100)
                .releaseDate(LocalDate.now())
                .build());

        MovieRelease releaseActive = movieReleaseRepository.save(MovieRelease.builder()
                .id(new MovieReleaseId(testMovie.getMovieId(), 2L))
                .movie(testMovie)
                .language(activeLang)
                .certificate(testCertificate)
                .releaseStatus(MovieReleaseStatus.ACTIVE)
                .movieDuration(110)
                .releaseDate(LocalDate.now())
                .build());

        // Customer GET releaseInactive -> 200 OK, $.language doesNotExist()
        mockMvc.perform(get("/api/movies/{movieId}/releases/{releaseId}", testMovie.getMovieId(), releaseInactive.getId().getMovieReleaseId()).with(customerAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.language").doesNotExist());

        // Host GET releaseInactive -> 200 OK, $.language doesNotExist()
        mockMvc.perform(get("/api/movies/{movieId}/releases/{releaseId}", testMovie.getMovieId(), releaseInactive.getId().getMovieReleaseId()).with(hostAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.language").doesNotExist());

        // Admin GET releaseInactive -> 200 OK, $.language exists with INACTIVE status
        mockMvc.perform(get("/api/movies/{movieId}/releases/{releaseId}", testMovie.getMovieId(), releaseInactive.getId().getMovieReleaseId()).with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.language").exists())
                .andExpect(jsonPath("$.language.languageStatus").value("INACTIVE"));

        // Customer GET releaseActive -> 200 OK, $.language exists with ACTIVE status
        mockMvc.perform(get("/api/movies/{movieId}/releases/{releaseId}", testMovie.getMovieId(), releaseActive.getId().getMovieReleaseId()).with(customerAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.language").exists())
                .andExpect(jsonPath("$.language.languageName").value(activeLang.getLanguageName()))
                .andExpect(jsonPath("$.language.languageStatus").value("ACTIVE"));
    }

    @Test
    @DisplayName("Customer and Host GET list releases omits language for inactive, includes for active")
    void customerAndHostGetListReleasesSanitization() throws Exception {
        Language inactiveLang = saveLanguage("InactL_" + UUID.randomUUID().toString().substring(0, 5), LanguageStatus.INACTIVE);

        Language activeLang = saveLanguage("ActL_" + UUID.randomUUID().toString().substring(0, 5), LanguageStatus.ACTIVE);

        movieReleaseRepository.save(MovieRelease.builder()
                .id(new MovieReleaseId(testMovie.getMovieId(), 1L))
                .movie(testMovie)
                .language(inactiveLang)
                .certificate(testCertificate)
                .releaseStatus(MovieReleaseStatus.ACTIVE)
                .movieDuration(100)
                .releaseDate(LocalDate.now())
                .build());

        movieReleaseRepository.save(MovieRelease.builder()
                .id(new MovieReleaseId(testMovie.getMovieId(), 2L))
                .movie(testMovie)
                .language(activeLang)
                .certificate(testCertificate)
                .releaseStatus(MovieReleaseStatus.ACTIVE)
                .movieDuration(110)
                .releaseDate(LocalDate.now())
                .build());

        // Customer GET releases list -> release 1 has no language, release 2 has language
        mockMvc.perform(get("/api/movies/{movieId}/releases", testMovie.getMovieId()).with(customerAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.movieReleaseId == 1)].language").doesNotExist())
                .andExpect(jsonPath("$[?(@.movieReleaseId == 2)].language").exists());

        // Admin GET releases list -> both releases have language
        mockMvc.perform(get("/api/movies/{movieId}/releases", testMovie.getMovieId()).with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.movieReleaseId == 1)].language.languageStatus").value("INACTIVE"))
                .andExpect(jsonPath("$[?(@.movieReleaseId == 2)].language.languageStatus").value("ACTIVE"));
    }
}

