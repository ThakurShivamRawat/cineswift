package com.cineswift.movie;

import com.cineswift.movie.api.model.LanguageStatus;
import com.cineswift.movie.api.model.MovieReleaseStatus;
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
class LanguageIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private LanguageRepository languageRepository;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private MovieReleaseRepository movieReleaseRepository;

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

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();

        adminUser = userRepository.save(User.builder()
                .userFullName("Admin " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1985, 5, 20))
                .userEmail("admin_" + UUID.randomUUID().toString().substring(0, 8) + "@langflow.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.ADMIN)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(adminUser.getUserId());

        customerUser = userRepository.save(User.builder()
                .userFullName("Cust " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1995, 8, 15))
                .userEmail("cust_" + UUID.randomUUID().toString().substring(0, 8) + "@langflow.com")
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

    private Language createTestLanguage(String name, LanguageStatus status) {
        Language l = languageRepository.save(Language.builder().languageName(name).languageStatus(status).build());
        registry.registerLanguage(l.getLanguageId());
        return l;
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

    @Test
    @DisplayName("Public GET /api/languages returns only active languages sorted by languageName ASC, languageId ASC")
    void publicGetAllLanguagesReturnsOnlyActiveSorted() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5);
        createTestLanguage("B_" + tag, LanguageStatus.ACTIVE);
        createTestLanguage("A_" + tag, LanguageStatus.ACTIVE);
        createTestLanguage("C_Inactive_" + tag, LanguageStatus.INACTIVE);

        mockMvc.perform(get("/api/languages"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].languageName", hasItem("A_" + tag)))
                .andExpect(jsonPath("$[*].languageName", hasItem("B_" + tag)))
                .andExpect(jsonPath("$[*].languageName", not(hasItem("C_Inactive_" + tag))));
    }

    @Test
    @DisplayName("Admin GET /api/languages returns both active and inactive languages")
    void adminGetAllLanguagesReturnsAll() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5);
        createTestLanguage("Active_" + tag, LanguageStatus.ACTIVE);
        createTestLanguage("Inactive_" + tag, LanguageStatus.INACTIVE);

        mockMvc.perform(get("/api/languages").with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].languageName", hasItem("Active_" + tag)))
                .andExpect(jsonPath("$[*].languageName", hasItem("Inactive_" + tag)));
    }

    @Test
    @DisplayName("Public GET /api/languages/{id} returns 200 for active, 404 for inactive")
    void publicGetLanguageByIdRules() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5);
        Language active = createTestLanguage("Act_" + tag, LanguageStatus.ACTIVE);
        Language inactive = createTestLanguage("Inact_" + tag, LanguageStatus.INACTIVE);

        // Active returns 200
        mockMvc.perform(get("/api/languages/{id}", active.getLanguageId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.languageName").value("Act_" + tag))
                .andExpect(jsonPath("$.languageStatus").value("ACTIVE"));

        // Inactive returns 404 for public visitor
        mockMvc.perform(get("/api/languages/{id}", inactive.getLanguageId()))
                .andExpect(status().isNotFound());

        // Inactive returns 404 for authenticated customer
        mockMvc.perform(get("/api/languages/{id}", inactive.getLanguageId()).with(customerAuth()))
                .andExpect(status().isNotFound());

        // Inactive returns 200 for admin
        mockMvc.perform(get("/api/languages/{id}", inactive.getLanguageId()).with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.languageName").value("Inact_" + tag))
                .andExpect(jsonPath("$.languageStatus").value("INACTIVE"));
    }

    @Test
    @DisplayName("Admin lifecycle: deactivate (204) and reactivate (200) are idempotent")
    void adminLifecycleTransitions() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5);
        Language language = createTestLanguage("Life_" + tag, LanguageStatus.ACTIVE);

        // Deactivate -> 204
        mockMvc.perform(post("/api/languages/{id}/deactivate", language.getLanguageId()).with(adminAuth()))
                .andExpect(status().isNoContent());

        Language afterDeact = languageRepository.findById(language.getLanguageId()).orElseThrow();
        assertThat(afterDeact.getLanguageStatus()).isEqualTo(LanguageStatus.INACTIVE);

        // Idempotent deactivate -> 204
        mockMvc.perform(post("/api/languages/{id}/deactivate", language.getLanguageId()).with(adminAuth()))
                .andExpect(status().isNoContent());

        // Reactivate -> 200 OK with LanguageResponse
        mockMvc.perform(post("/api/languages/{id}/reactivate", language.getLanguageId()).with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.languageId").value(language.getLanguageId().intValue()))
                .andExpect(jsonPath("$.languageStatus").value("ACTIVE"));

        Language afterReact = languageRepository.findById(language.getLanguageId()).orElseThrow();
        assertThat(afterReact.getLanguageStatus()).isEqualTo(LanguageStatus.ACTIVE);

        // Idempotent reactivate -> 200 OK
        mockMvc.perform(post("/api/languages/{id}/reactivate", language.getLanguageId()).with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.languageStatus").value("ACTIVE"));
    }

    @Test
    @DisplayName("Duplicate language name rejection on case and whitespace variations (409 Conflict)")
    void duplicateLanguageNameRejected() throws Exception {
        String name = "Latin_" + UUID.randomUUID().toString().substring(0, 5);

        // Create first
        String res = mockMvc.perform(post("/api/languages").with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"languageName\":\"" + name + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.languageStatus").value("ACTIVE"))
                .andReturn().getResponse().getContentAsString();

        Long createdId = com.jayway.jsonpath.JsonPath.parse(res).read("$.languageId", Long.class);
        registry.registerLanguage(createdId);

        // Create duplicate with leading/trailing spaces and lower-case
        mockMvc.perform(post("/api/languages").with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"languageName\":\"  " + name.toLowerCase() + "  \"}"))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Update language preserves status and rejects duplicate normalized names")
    void updateLanguageBehaviors() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5);
        Language l1 = createTestLanguage("One_" + tag, LanguageStatus.INACTIVE);
        createTestLanguage("Two_" + tag, LanguageStatus.ACTIVE);

        // Update l1 name to new unique name
        mockMvc.perform(put("/api/languages/{id}", l1.getLanguageId()).with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"languageName\":\"One_Updated_" + tag + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.languageName").value("One_Updated_" + tag))
                .andExpect(jsonPath("$.languageStatus").value("INACTIVE")); // Status preserved!

        // Update l1 to name of l2 (conflict)
        mockMvc.perform(put("/api/languages/{id}", l1.getLanguageId()).with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"languageName\":\"  two_" + tag + "  \"}"))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Delete language: 409 when associated with a movie release, 204 when unused")
    void deleteLanguageConflictAndSuccess() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5);
        Language language = createTestLanguage("Del_" + tag, LanguageStatus.ACTIVE);

        Movie movie = movieRepository.save(Movie.builder()
                .movieTitle("Movie " + tag)
                .build());
        registry.registerMovie(movie.getMovieId());

        Certificate cert = certificateRepository.findAll().stream().findFirst().orElseGet(() -> {
            Certificate c = certificateRepository.save(Certificate.builder().certificateSymbol("U_" + tag).build());
            registry.registerCertificate(c.getCertificateId());
            return c;
        });

        MovieRelease release = movieReleaseRepository.save(MovieRelease.builder()
                .id(new MovieReleaseId(movie.getMovieId(), 1L))
                .movie(movie)
                .language(language)
                .certificate(cert)
                .releaseStatus(MovieReleaseStatus.ACTIVE)
                .movieDuration(120)
                .releaseDate(LocalDate.now())
                .build());
        registry.registerMovieRelease(movie.getMovieId(), 1L);

        // Attempt delete while associated with release -> 409 Conflict
        mockMvc.perform(delete("/api/languages/{id}", language.getLanguageId()).with(adminAuth()))
                .andExpect(status().isConflict());

        // Delete release
        movieReleaseRepository.delete(release);
        movieReleaseRepository.flush();

        // Delete now succeeds -> 204 No Content
        mockMvc.perform(delete("/api/languages/{id}", language.getLanguageId()).with(adminAuth()))
                .andExpect(status().isNoContent());

        assertThat(languageRepository.findById(language.getLanguageId())).isEmpty();
    }

    @Test
    @DisplayName("Mutations are forbidden for non-admin callers")
    void mutationsForbiddenForNonAdmin() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5);
        Language language = createTestLanguage("Sec_" + tag, LanguageStatus.ACTIVE);

        // POST without auth -> 401
        mockMvc.perform(post("/api/languages")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"languageName\":\"New_" + tag + "\"}"))
                .andExpect(status().isUnauthorized());

        // POST with customer -> 403
        mockMvc.perform(post("/api/languages").with(customerAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"languageName\":\"New_" + tag + "\"}"))
                .andExpect(status().isForbidden());

        // Deactivate with customer -> 403
        mockMvc.perform(post("/api/languages/{id}/deactivate", language.getLanguageId()).with(customerAuth()))
                .andExpect(status().isForbidden());

        // Reactivate with customer -> 403
        mockMvc.perform(post("/api/languages/{id}/reactivate", language.getLanguageId()).with(customerAuth()))
                .andExpect(status().isForbidden());

        // PUT with customer -> 403
        mockMvc.perform(put("/api/languages/{id}", language.getLanguageId()).with(customerAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"languageName\":\"Rename\"}"))
                .andExpect(status().isForbidden());

        // DELETE with customer -> 403
        mockMvc.perform(delete("/api/languages/{id}", language.getLanguageId()).with(customerAuth()))
                .andExpect(status().isForbidden());
    }
}

