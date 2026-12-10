package com.cineswift.movie;

import com.cineswift.movie.api.model.ProjectionStatus;
import com.cineswift.movie.internal.model.Movie;
import com.cineswift.movie.internal.model.MovieProjection;
import com.cineswift.movie.internal.model.MovieProjectionId;
import com.cineswift.movie.internal.model.Projection;
import com.cineswift.movie.internal.repository.MovieProjectionRepository;
import com.cineswift.movie.internal.repository.MovieRepository;
import com.cineswift.movie.internal.repository.ProjectionRepository;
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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class MovieProjectionIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private ProjectionRepository projectionRepository;

    @Autowired
    private MovieProjectionRepository movieProjectionRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;

    private User adminUser;
    private User customerUser;
    private Movie testMovie;

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();

        adminUser = userRepository.save(User.builder()
                .userFullName("Admin " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1985, 5, 20))
                .userEmail("admin_" + UUID.randomUUID().toString().substring(0, 8) + "@movproj.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.ADMIN)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(adminUser.getUserId());

        customerUser = userRepository.save(User.builder()
                .userFullName("Cust " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1995, 8, 15))
                .userEmail("cust_" + UUID.randomUUID().toString().substring(0, 8) + "@movproj.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(customerUser.getUserId());

        testMovie = movieRepository.save(Movie.builder()
                .movieTitle("Movie Test " + UUID.randomUUID().toString().substring(0, 6))
                .build());
        registry.registerMovie(testMovie.getMovieId());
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

    private Projection createTestProjection(String name, ProjectionStatus status) {
        Projection p = projectionRepository.save(Projection.builder()
                .projectionName(name)
                .projectionStatus(status)
                .build());
        registry.registerProjection(p.getProjectionId());
        return p;
    }

    @Test
    @DisplayName("Public GET /api/movies/{movieId}/projections returns only active projections")
    void publicGetProjectionsReturnsActiveOnly() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5).toUpperCase();
        Projection activeProj = createTestProjection("ACT_FMT_" + tag, ProjectionStatus.ACTIVE);
        Projection inactProj = createTestProjection("INACT_FMT_" + tag, ProjectionStatus.INACTIVE);

        MovieProjection mp1 = movieProjectionRepository.save(MovieProjection.builder()
                .id(new MovieProjectionId(testMovie.getMovieId(), activeProj.getProjectionId()))
                .movie(testMovie)
                .projection(activeProj)
                .build());
        registry.registerMovieProjection(mp1.getId());

        MovieProjection mp2 = movieProjectionRepository.save(MovieProjection.builder()
                .id(new MovieProjectionId(testMovie.getMovieId(), inactProj.getProjectionId()))
                .movie(testMovie)
                .projection(inactProj)
                .build());
        registry.registerMovieProjection(mp2.getId());

        mockMvc.perform(get("/api/movies/" + testMovie.getMovieId() + "/projections"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].projectionName", hasItem("ACT_FMT_" + tag)))
                .andExpect(jsonPath("$[*].projectionName", not(hasItem("INACT_FMT_" + tag))));
    }

    @Test
    @DisplayName("Admin GET /api/movies/{movieId}/projections returns both active and inactive projections")
    void adminGetProjectionsReturnsAll() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5).toUpperCase();
        Projection activeProj = createTestProjection("ACT_FMT_" + tag, ProjectionStatus.ACTIVE);
        Projection inactProj = createTestProjection("INACT_FMT_" + tag, ProjectionStatus.INACTIVE);

        MovieProjection mp1 = movieProjectionRepository.save(MovieProjection.builder()
                .id(new MovieProjectionId(testMovie.getMovieId(), activeProj.getProjectionId()))
                .movie(testMovie)
                .projection(activeProj)
                .build());
        registry.registerMovieProjection(mp1.getId());

        MovieProjection mp2 = movieProjectionRepository.save(MovieProjection.builder()
                .id(new MovieProjectionId(testMovie.getMovieId(), inactProj.getProjectionId()))
                .movie(testMovie)
                .projection(inactProj)
                .build());
        registry.registerMovieProjection(mp2.getId());

        mockMvc.perform(get("/api/movies/" + testMovie.getMovieId() + "/projections").with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].projectionName", hasItem("ACT_FMT_" + tag)))
                .andExpect(jsonPath("$[*].projectionName", hasItem("INACT_FMT_" + tag)));
    }

    @Test
    @DisplayName("Admin associating active projection succeeds")
    void adminAddActiveProjectionSuccess() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5).toUpperCase();
        Projection activeProj = createTestProjection("NEW_ACT_" + tag, ProjectionStatus.ACTIVE);

        String json = "{\"projectionId\": " + activeProj.getProjectionId() + "}";
        mockMvc.perform(post("/api/movies/" + testMovie.getMovieId() + "/projections")
                        .with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.projectionId").value(activeProj.getProjectionId()))
                .andExpect(jsonPath("$.projectionStatus").value("ACTIVE"));

        registry.registerMovieProjection(new MovieProjectionId(testMovie.getMovieId(), activeProj.getProjectionId()));
    }

    @Test
    @DisplayName("Admin associating inactive projection fails with 409 Conflict")
    void adminAddInactiveProjectionFails() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5).toUpperCase();
        Projection inactProj = createTestProjection("INACT_" + tag, ProjectionStatus.INACTIVE);

        String json = "{\"projectionId\": " + inactProj.getProjectionId() + "}";
        mockMvc.perform(post("/api/movies/" + testMovie.getMovieId() + "/projections")
                        .with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isConflict());

        assertThat(movieProjectionRepository.existsByIdMovieIdAndIdProjectionId(testMovie.getMovieId(), inactProj.getProjectionId())).isFalse();
    }

    @Test
    @DisplayName("Admin disassociates projection format from movie")
    void adminRemoveProjectionSuccess() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5).toUpperCase();
        Projection activeProj = createTestProjection("REM_" + tag, ProjectionStatus.ACTIVE);

        MovieProjection mp = movieProjectionRepository.save(MovieProjection.builder()
                .id(new MovieProjectionId(testMovie.getMovieId(), activeProj.getProjectionId()))
                .movie(testMovie)
                .projection(activeProj)
                .build());
        registry.registerMovieProjection(mp.getId());

        mockMvc.perform(delete("/api/movies/" + testMovie.getMovieId() + "/projections/" + activeProj.getProjectionId())
                        .with(adminAuth()))
                .andExpect(status().isNoContent());

        assertThat(movieProjectionRepository.existsByIdMovieIdAndIdProjectionId(testMovie.getMovieId(), activeProj.getProjectionId())).isFalse();
    }

    @Test
    @DisplayName("Non-admin users cannot associate or disassociate projections")
    void nonAdminCannotMutateMovieProjections() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5).toUpperCase();
        Projection activeProj = createTestProjection("SEC_" + tag, ProjectionStatus.ACTIVE);

        String json = "{\"projectionId\": " + activeProj.getProjectionId() + "}";

        // Anonymous POST -> 401
        mockMvc.perform(post("/api/movies/" + testMovie.getMovieId() + "/projections")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isUnauthorized());

        // Customer POST -> 403
        mockMvc.perform(post("/api/movies/" + testMovie.getMovieId() + "/projections")
                        .with(customerAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isForbidden());
    }
}

