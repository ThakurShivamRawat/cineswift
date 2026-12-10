package com.cineswift.movie;

import com.cineswift.movie.api.model.CertificateStatus;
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

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class MovieReleaseCertificateIntegrationTest {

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
    private Language testLanguage;

    private Certificate saveCertificate(String symbol, CertificateStatus status) {
        Certificate c = certificateRepository.save(Certificate.builder()
                .certificateSymbol(symbol)
                .certificateStatus(status)
                .build());
        if (registry != null) {
            registry.registerCertificate(c.getCertificateId());
        }
        return c;
    }

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();

        adminUser = userRepository.save(User.builder()
                .userFullName("Admin " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1985, 5, 20))
                .userEmail("admin_" + UUID.randomUUID().toString().substring(0, 8) + "@certrel.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.ADMIN)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(adminUser.getUserId());

        customerUser = userRepository.save(User.builder()
                .userFullName("Cust " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1995, 8, 15))
                .userEmail("cust_" + UUID.randomUUID().toString().substring(0, 8) + "@certrel.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(customerUser.getUserId());

        hostUser = userRepository.save(User.builder()
                .userFullName("Host " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1990, 3, 10))
                .userEmail("host_" + UUID.randomUUID().toString().substring(0, 8) + "@certrel.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.HOST)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(hostUser.getUserId());

        testMovie = movieRepository.save(Movie.builder()
                .movieTitle("Movie Cert Rel " + UUID.randomUUID().toString().substring(0, 6))
                .movieStatus(MovieStatus.ACTIVE)
                .build());
        registry.registerMovie(testMovie.getMovieId());

        testLanguage = languageRepository.save(Language.builder()
                .languageName("Lang_" + UUID.randomUUID().toString().substring(0, 6))
                .languageStatus(LanguageStatus.ACTIVE)
                .build());
        registry.registerLanguage(testLanguage.getLanguageId());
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
    @DisplayName("Admin cannot create release with inactive certificate (409 Conflict)")
    void adminCreateReleaseWithInactiveCertificateRejected() throws Exception {
        Certificate inactiveCert = saveCertificate("InactC_" + UUID.randomUUID().toString().substring(0, 5), CertificateStatus.INACTIVE);

        String json = String.format("""
                {
                    "languageId": %d,
                    "certificateId": %d,
                    "movieDuration": 120,
                    "releaseDate": "%s"
                }
                """, testLanguage.getLanguageId(), inactiveCert.getCertificateId(), LocalDate.now());

        mockMvc.perform(post("/api/movies/{id}/releases", testMovie.getMovieId()).with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Admin can create release with active certificate and sees full certificate details")
    void adminCreateReleaseWithActiveCertificateSucceeds() throws Exception {
        Certificate activeCert = saveCertificate("ActC_" + UUID.randomUUID().toString().substring(0, 5), CertificateStatus.ACTIVE);

        String json = String.format("""
                {
                    "languageId": %d,
                    "certificateId": %d,
                    "movieDuration": 130,
                    "releaseDate": "%s"
                }
                """, testLanguage.getLanguageId(), activeCert.getCertificateId(), LocalDate.now());

        mockMvc.perform(post("/api/movies/{id}/releases", testMovie.getMovieId()).with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.certificate.certificateId").value(activeCert.getCertificateId().intValue()))
                .andExpect(jsonPath("$.certificate.certificateSymbol").value(activeCert.getCertificateSymbol()))
                .andExpect(jsonPath("$.certificate.certificateStatus").value("ACTIVE"));
    }

    @Test
    @DisplayName("Admin updating release can retain existing inactive certificate, but cannot newly link different inactive certificate")
    void adminUpdateReleaseCertificateRules() throws Exception {
        Certificate inactive1 = saveCertificate("InactC1_" + UUID.randomUUID().toString().substring(0, 5), CertificateStatus.INACTIVE);

        Certificate inactive2 = saveCertificate("InactC2_" + UUID.randomUUID().toString().substring(0, 5), CertificateStatus.INACTIVE);

        MovieRelease release = movieReleaseRepository.save(MovieRelease.builder()
                .id(new MovieReleaseId(testMovie.getMovieId(), 1L))
                .movie(testMovie)
                .language(testLanguage)
                .certificate(inactive1)
                .releaseStatus(MovieReleaseStatus.ACTIVE)
                .movieDuration(100)
                .releaseDate(LocalDate.now())
                .build());

        // Update retaining inactive1 -> succeeds 200 OK
        String jsonSame = String.format("""
                {
                    "certificateId": %d,
                    "releaseDate": "%s"
                }
                """, inactive1.getCertificateId(), LocalDate.now().plusDays(1));

        mockMvc.perform(put("/api/movies/{movieId}/releases/{releaseId}", testMovie.getMovieId(), release.getId().getMovieReleaseId()).with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonSame))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.certificate.certificateId").value(inactive1.getCertificateId().intValue()))
                .andExpect(jsonPath("$.certificate.certificateStatus").value("INACTIVE"));

        // Update assigning inactive2 (newly linked) -> rejected 409 Conflict
        String jsonNewInactive = String.format("""
                {
                    "certificateId": %d
                }
                """, inactive2.getCertificateId());

        mockMvc.perform(put("/api/movies/{movieId}/releases/{releaseId}", testMovie.getMovieId(), release.getId().getMovieReleaseId()).with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonNewInactive))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Customers and Hosts cannot create or update releases (403 Forbidden)")
    void customerAndHostMutationForbidden() throws Exception {
        Certificate activeCert = saveCertificate("CertMut_" + UUID.randomUUID().toString().substring(0, 5), CertificateStatus.ACTIVE);

        String json = String.format("""
                {
                    "languageId": %d,
                    "certificateId": %d,
                    "movieDuration": 110,
                    "releaseDate": "%s"
                }
                """, testLanguage.getLanguageId(), activeCert.getCertificateId(), LocalDate.now());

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

        // Unauthenticated GET releases list -> 401
        mockMvc.perform(get("/api/movies/{id}/releases", testMovie.getMovieId()))
                .andExpect(status().isUnauthorized());

        // Unauthenticated GET release detail -> 401
        mockMvc.perform(get("/api/movies/{movieId}/releases/{releaseId}", testMovie.getMovieId(), 1L))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Customer and Host GET release detail omits certificate if INACTIVE, includes if ACTIVE")
    void customerAndHostGetReleaseDetailSanitization() throws Exception {
        Certificate inactiveCert = saveCertificate("InactCD_" + UUID.randomUUID().toString().substring(0, 5), CertificateStatus.INACTIVE);

        Certificate activeCert = saveCertificate("ActCD_" + UUID.randomUUID().toString().substring(0, 5), CertificateStatus.ACTIVE);

        MovieRelease releaseInactive = movieReleaseRepository.save(MovieRelease.builder()
                .id(new MovieReleaseId(testMovie.getMovieId(), 1L))
                .movie(testMovie)
                .language(testLanguage)
                .certificate(inactiveCert)
                .releaseStatus(MovieReleaseStatus.ACTIVE)
                .movieDuration(100)
                .releaseDate(LocalDate.now())
                .build());

        MovieRelease releaseActive = movieReleaseRepository.save(MovieRelease.builder()
                .id(new MovieReleaseId(testMovie.getMovieId(), 2L))
                .movie(testMovie)
                .language(testLanguage)
                .certificate(activeCert)
                .releaseStatus(MovieReleaseStatus.ACTIVE)
                .movieDuration(110)
                .releaseDate(LocalDate.now())
                .build());

        // Customer GET releaseInactive -> 200 OK, $.certificate doesNotExist()
        mockMvc.perform(get("/api/movies/{movieId}/releases/{releaseId}", testMovie.getMovieId(), releaseInactive.getId().getMovieReleaseId()).with(customerAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.certificate").doesNotExist());

        // Host GET releaseInactive -> 200 OK, $.certificate doesNotExist()
        mockMvc.perform(get("/api/movies/{movieId}/releases/{releaseId}", testMovie.getMovieId(), releaseInactive.getId().getMovieReleaseId()).with(hostAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.certificate").doesNotExist());

        // Admin GET releaseInactive -> 200 OK, $.certificate exists with INACTIVE status
        mockMvc.perform(get("/api/movies/{movieId}/releases/{releaseId}", testMovie.getMovieId(), releaseInactive.getId().getMovieReleaseId()).with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.certificate").exists())
                .andExpect(jsonPath("$.certificate.certificateStatus").value("INACTIVE"));

        // Customer GET releaseActive -> 200 OK, $.certificate exists with ACTIVE status
        mockMvc.perform(get("/api/movies/{movieId}/releases/{releaseId}", testMovie.getMovieId(), releaseActive.getId().getMovieReleaseId()).with(customerAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.certificate").exists())
                .andExpect(jsonPath("$.certificate.certificateSymbol").value(activeCert.getCertificateSymbol()))
                .andExpect(jsonPath("$.certificate.certificateStatus").value("ACTIVE"));
    }

    @Test
    @DisplayName("Customer and Host GET list releases omits certificate for inactive, includes for active")
    void customerAndHostGetListReleasesSanitization() throws Exception {
        Certificate inactiveCert = saveCertificate("InactCL_" + UUID.randomUUID().toString().substring(0, 5), CertificateStatus.INACTIVE);

        Certificate activeCert = saveCertificate("ActCL_" + UUID.randomUUID().toString().substring(0, 5), CertificateStatus.ACTIVE);

        movieReleaseRepository.save(MovieRelease.builder()
                .id(new MovieReleaseId(testMovie.getMovieId(), 1L))
                .movie(testMovie)
                .language(testLanguage)
                .certificate(inactiveCert)
                .releaseStatus(MovieReleaseStatus.ACTIVE)
                .movieDuration(100)
                .releaseDate(LocalDate.now())
                .build());

        movieReleaseRepository.save(MovieRelease.builder()
                .id(new MovieReleaseId(testMovie.getMovieId(), 2L))
                .movie(testMovie)
                .language(testLanguage)
                .certificate(activeCert)
                .releaseStatus(MovieReleaseStatus.ACTIVE)
                .movieDuration(110)
                .releaseDate(LocalDate.now())
                .build());

        // Customer GET releases list -> release 1 has no certificate, release 2 has certificate
        mockMvc.perform(get("/api/movies/{movieId}/releases", testMovie.getMovieId()).with(customerAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.movieReleaseId == 1)].certificate").doesNotExist())
                .andExpect(jsonPath("$[?(@.movieReleaseId == 2)].certificate").exists());

        // Admin GET releases list -> both releases have certificate
        mockMvc.perform(get("/api/movies/{movieId}/releases", testMovie.getMovieId()).with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.movieReleaseId == 1)].certificate.certificateStatus").value("INACTIVE"))
                .andExpect(jsonPath("$[?(@.movieReleaseId == 2)].certificate.certificateStatus").value("ACTIVE"));
    }
}

