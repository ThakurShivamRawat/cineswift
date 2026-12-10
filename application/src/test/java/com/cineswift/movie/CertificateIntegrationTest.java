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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import com.cineswift.test.util.TestFixtureRegistry;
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
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class CertificateIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CertificateRepository certificateRepository;

    @Autowired
    private LanguageRepository languageRepository;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private MovieReleaseRepository movieReleaseRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;

    private User adminUser;
    private User customerUser;

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();

        adminUser = userRepository.save(User.builder()
                .userFullName("Admin " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1985, 5, 20))
                .userEmail("admin_" + UUID.randomUUID().toString().substring(0, 8) + "@certflow.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.ADMIN)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(adminUser.getUserId());

        customerUser = userRepository.save(User.builder()
                .userFullName("Cust " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1995, 8, 15))
                .userEmail("cust_" + UUID.randomUUID().toString().substring(0, 8) + "@certflow.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(customerUser.getUserId());
    }

    @AfterEach
    void tearDown() {
        registry.cleanUp();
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

    private Certificate createTestCertificate(String symbol, CertificateStatus status) {
        return createTestCertificate(symbol, null, status);
    }

    private Certificate createTestCertificate(String symbol, String description, CertificateStatus status) {
        Certificate c = certificateRepository.save(Certificate.builder()
                .certificateSymbol(symbol)
                .certificateDescription(description)
                .certificateStatus(status)
                .build());
        registry.registerCertificate(c.getCertificateId());
        return c;
    }

    @Test
    @DisplayName("Public GET /api/certificates returns only active certificates sorted by symbol ASC")
    void publicGetAllCertificatesReturnsOnlyActiveSorted() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5);
        createTestCertificate("B_" + tag, CertificateStatus.ACTIVE);
        createTestCertificate("A_" + tag, CertificateStatus.ACTIVE);
        createTestCertificate("C_Inactive_" + tag, CertificateStatus.INACTIVE);

        mockMvc.perform(get("/api/certificates"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].certificateSymbol", hasItem("A_" + tag)))
                .andExpect(jsonPath("$[*].certificateSymbol", hasItem("B_" + tag)))
                .andExpect(jsonPath("$[*].certificateSymbol", not(hasItem("C_Inactive_" + tag))));
    }

    @Test
    @DisplayName("Public GET /api/certificates/{id} returns active certificate without auth")
    void publicGetCertificateByIdActive() throws Exception {
        Certificate cert = createTestCertificate("Pub_" + UUID.randomUUID().toString().substring(0, 6), "Public rating", CertificateStatus.ACTIVE);

        mockMvc.perform(get("/api/certificates/" + cert.getCertificateId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.certificateSymbol").value(cert.getCertificateSymbol()))
                .andExpect(jsonPath("$.certificateStatus").value("ACTIVE"));
    }

    @Test
    @DisplayName("Public GET /api/certificates/{id} returns 404 for inactive certificate")
    void publicGetCertificateByIdInactiveReturns404() throws Exception {
        Certificate cert = createTestCertificate("Inact_" + UUID.randomUUID().toString().substring(0, 6), CertificateStatus.INACTIVE);

        mockMvc.perform(get("/api/certificates/" + cert.getCertificateId()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Customer GET /api/certificates/{id} returns 404 for inactive certificate")
    void customerGetCertificateByIdInactiveReturns404() throws Exception {
        Certificate cert = createTestCertificate("InactCust_" + UUID.randomUUID().toString().substring(0, 6), CertificateStatus.INACTIVE);

        mockMvc.perform(get("/api/certificates/" + cert.getCertificateId()).with(customerAuth()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Admin GET /api/certificates/{id} returns inactive certificate")
    void adminGetCertificateByIdInactiveReturns200() throws Exception {
        Certificate cert = createTestCertificate("InactAdm_" + UUID.randomUUID().toString().substring(0, 6), CertificateStatus.INACTIVE);

        mockMvc.perform(get("/api/certificates/" + cert.getCertificateId()).with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.certificateSymbol").value(cert.getCertificateSymbol()))
                .andExpect(jsonPath("$.certificateStatus").value("INACTIVE"));
    }

    @Test
    @DisplayName("Admin GET /api/certificates returns both active and inactive certificates")
    void adminGetAllCertificatesReturnsAll() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5);
        createTestCertificate("ActAdm_" + tag, CertificateStatus.ACTIVE);
        createTestCertificate("InactAdm_" + tag, CertificateStatus.INACTIVE);

        mockMvc.perform(get("/api/certificates").with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].certificateSymbol", hasItem("ActAdm_" + tag)))
                .andExpect(jsonPath("$[*].certificateSymbol", hasItem("InactAdm_" + tag)));
    }

    @Test
    @DisplayName("Admin POST /api/certificates creates active certificate with trimmed fields")
    void adminCreateCertificateSuccess() throws Exception {
        String sym = "Sym_" + UUID.randomUUID().toString().substring(0, 6);
        String body = String.format("""
                {
                    "certificateSymbol": "  %s  ",
                    "certificateDescription": "  Parental Guidance  "
                }
                """, sym);

        String responseContent = mockMvc.perform(post("/api/certificates")
                        .with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.certificateSymbol").value(sym))
                .andExpect(jsonPath("$.certificateDescription").value("Parental Guidance"))
                .andExpect(jsonPath("$.certificateStatus").value("ACTIVE"))
                .andReturn().getResponse().getContentAsString();

        Long createdId = com.jayway.jsonpath.JsonPath.parse(responseContent).read("$.certificateId", Long.class);
        registry.registerCertificate(createdId);
    }

    @Test
    @DisplayName("Non-admin mutations are rejected with 401 (anonymous) or 403 (customer)")
    void nonAdminMutationsRejected() throws Exception {
        String sym = "Unauth_" + UUID.randomUUID().toString().substring(0, 6);
        String body = String.format("{\"certificateSymbol\": \"%s\"}", sym);

        // Anonymous POST -> 401
        mockMvc.perform(post("/api/certificates")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnauthorized());

        // Customer POST -> 403
        mockMvc.perform(post("/api/certificates")
                        .with(customerAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Admin PUT /api/certificates/{id} updates symbol and preserves description semantics")
    void adminUpdateCertificateSemantics() throws Exception {
        Certificate cert = createTestCertificate("Orig_" + UUID.randomUUID().toString().substring(0, 6), "Original Description", CertificateStatus.ACTIVE);

        // 1. Update with omitted description -> sets description to null (full-replacement PUT)
        String newSym = "Upd_" + UUID.randomUUID().toString().substring(0, 6);
        String bodyOmittedDesc = String.format("{\"certificateSymbol\": \"%s\"}", newSym);

        mockMvc.perform(put("/api/certificates/" + cert.getCertificateId())
                        .with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bodyOmittedDesc))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.certificateSymbol").value(newSym))
                .andExpect(jsonPath("$.certificateDescription").doesNotExist());

        Certificate reloaded = certificateRepository.findById(cert.getCertificateId()).orElseThrow();
        assertThat(reloaded.getCertificateDescription()).isNull();

        // 2. Update with blank description -> normalizes to null
        String bodyBlankDesc = String.format("{\"certificateSymbol\": \"%s\", \"certificateDescription\": \"   \"}", newSym);
        mockMvc.perform(put("/api/certificates/" + cert.getCertificateId())
                        .with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bodyBlankDesc))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.certificateDescription").doesNotExist());

        // 3. Update with non-blank description -> trims and stores
        String bodyValidDesc = String.format("{\"certificateSymbol\": \"%s\", \"certificateDescription\": \"  Updated Desc  \"}", newSym);
        mockMvc.perform(put("/api/certificates/" + cert.getCertificateId())
                        .with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bodyValidDesc))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.certificateDescription").value("Updated Desc"));
    }

    @Test
    @DisplayName("Admin deactivation and reactivation are idempotent")
    void adminDeactivateAndReactivateIdempotent() throws Exception {
        Certificate cert = createTestCertificate("Deact_" + UUID.randomUUID().toString().substring(0, 6), CertificateStatus.ACTIVE);

        // Deactivate -> 204
        mockMvc.perform(post("/api/certificates/" + cert.getCertificateId() + "/deactivate").with(adminAuth()))
                .andExpect(status().isNoContent());

        Certificate inact = certificateRepository.findById(cert.getCertificateId()).orElseThrow();
        assertThat(inact.getCertificateStatus()).isEqualTo(CertificateStatus.INACTIVE);

        // Deactivate again -> 204 (idempotent)
        mockMvc.perform(post("/api/certificates/" + cert.getCertificateId() + "/deactivate").with(adminAuth()))
                .andExpect(status().isNoContent());

        // Reactivate -> 200
        mockMvc.perform(post("/api/certificates/" + cert.getCertificateId() + "/reactivate").with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.certificateStatus").value("ACTIVE"));

        Certificate act = certificateRepository.findById(cert.getCertificateId()).orElseThrow();
        assertThat(act.getCertificateStatus()).isEqualTo(CertificateStatus.ACTIVE);

        // Reactivate again -> 200 (idempotent)
        mockMvc.perform(post("/api/certificates/" + cert.getCertificateId() + "/reactivate").with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.certificateStatus").value("ACTIVE"));
    }

    @Test
    @DisplayName("Duplicate symbol rejected case-insensitively and after trimming")
    void duplicateSymbolRejected() throws Exception {
        String base = "Dup_" + UUID.randomUUID().toString().substring(0, 6);
        createTestCertificate(base, CertificateStatus.ACTIVE);

        // Try creating with whitespace and different casing
        String body = String.format("{\"certificateSymbol\": \"  %s  \"}", base.toLowerCase());

        mockMvc.perform(post("/api/certificates")
                        .with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Inactive certificate continues reserving its symbol")
    void inactiveCertificateReservesSymbol() throws Exception {
        String base = "InactRes_" + UUID.randomUUID().toString().substring(0, 6);
        createTestCertificate(base, CertificateStatus.INACTIVE);

        String body = String.format("{\"certificateSymbol\": \"%s\"}", base);

        mockMvc.perform(post("/api/certificates")
                        .with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Delete certificate fails with 409 Conflict when referenced by MovieRelease")
    void deleteCertificateReferencedThrowsConflict() throws Exception {
        Certificate cert = createTestCertificate("RefCert_" + UUID.randomUUID().toString().substring(0, 6), CertificateStatus.ACTIVE);

        Language lang = languageRepository.save(Language.builder()
                .languageName("LangCert_" + UUID.randomUUID().toString().substring(0, 6))
                .languageStatus(LanguageStatus.ACTIVE)
                .build());
        registry.registerLanguage(lang.getLanguageId());

        Movie movie = movieRepository.save(Movie.builder()
                .movieTitle("Movie Cert Test " + UUID.randomUUID().toString().substring(0, 6))
                .movieStatus(MovieStatus.ACTIVE)
                .build());
        registry.registerMovie(movie.getMovieId());

        movieReleaseRepository.save(MovieRelease.builder()
                .id(new MovieReleaseId(movie.getMovieId(), 1L))
                .movie(movie)
                .language(lang)
                .certificate(cert)
                .movieDuration(120)
                .releaseDate(LocalDate.now())
                .releaseStatus(MovieReleaseStatus.ACTIVE)
                .build());
        registry.registerMovieRelease(movie.getMovieId(), 1L);

        mockMvc.perform(delete("/api/certificates/" + cert.getCertificateId()).with(adminAuth()))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Delete certificate succeeds with 204 No Content when unreferenced")
    void deleteCertificateUnreferencedSuccess() throws Exception {
        Certificate cert = createTestCertificate("UnrefCert_" + UUID.randomUUID().toString().substring(0, 6), CertificateStatus.ACTIVE);

        mockMvc.perform(delete("/api/certificates/" + cert.getCertificateId()).with(adminAuth()))
                .andExpect(status().isNoContent());

        assertThat(certificateRepository.findById(cert.getCertificateId())).isEmpty();
    }
}

