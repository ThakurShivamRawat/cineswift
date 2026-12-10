package com.cineswift.movie;

import com.cineswift.movie.api.model.MovieStatus;
import com.cineswift.movie.internal.model.Movie;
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
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class MoviePaginationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MovieRepository movieRepository;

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
                .userEmail("admin_" + UUID.randomUUID().toString().substring(0, 8) + "@pageflow.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.ADMIN)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(adminUser.getUserId());

        customerUser = userRepository.save(User.builder()
                .userFullName("Cust " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1995, 8, 15))
                .userEmail("cust_" + UUID.randomUUID().toString().substring(0, 8) + "@pageflow.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(customerUser.getUserId());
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

    private Movie createMovie(String title, MovieStatus status) {
        Movie movie = movieRepository.save(Movie.builder()
                .movieTitle(title)
                .movieDescription("Description for " + title)
                .movieStatus(status)
                .build());
        if (registry != null) {
            registry.registerMovie(movie.getMovieId());
        }
        return movie;
    }

    @Test
    @DisplayName("Pagination: Default parameters return 20 active movies with PageResponse envelope")
    void defaultPaginationParameters() throws Exception {
        String uniquePrefix = "PagingDef_" + UUID.randomUUID().toString().substring(0, 6);
        for (int i = 1; i <= 5; i++) {
            createMovie(uniquePrefix + " " + i, MovieStatus.ACTIVE);
        }

        mockMvc.perform(get("/api/movies")
                        .with(customerAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.totalElements").isNumber())
                .andExpect(jsonPath("$.totalPages").isNumber());
    }

    @Test
    @DisplayName("Visibility: Customer cannot see INACTIVE movies even if requesting status=INACTIVE or ALL")
    void customerVisibilityRestrictedToActive() throws Exception {
        String unique = UUID.randomUUID().toString().substring(0, 6);
        Movie activeMovie = createMovie("CustActive_" + unique, MovieStatus.ACTIVE);
        Movie inactiveMovie = createMovie("CustInactive_" + unique, MovieStatus.INACTIVE);

        // Customer requests status=INACTIVE -> service filters to ACTIVE only, inactive movie is NOT present
        mockMvc.perform(get("/api/movies?status=INACTIVE")
                        .with(customerAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.movieId == " + inactiveMovie.getMovieId() + ")]").doesNotExist());

        // Customer requests status=ALL -> service filters to ACTIVE only, inactive movie is NOT present
        mockMvc.perform(get("/api/movies?status=ALL")
                        .with(customerAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.movieId == " + inactiveMovie.getMovieId() + ")]").doesNotExist());

        // Admin requests status=INACTIVE -> inactive movie IS present
        mockMvc.perform(get("/api/movies?status=INACTIVE&sortBy=movieId&sortDir=DESC")
                        .with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.movieId == " + inactiveMovie.getMovieId() + ")]").exists());

        // Admin requests status=ALL -> both active and inactive are present
        mockMvc.perform(get("/api/movies?status=ALL&sortBy=movieId&sortDir=DESC")
                        .with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.movieId == " + activeMovie.getMovieId() + ")]").exists())
                .andExpect(jsonPath("$.content[?(@.movieId == " + inactiveMovie.getMovieId() + ")]").exists());
    }

    @Test
    @DisplayName("Validation: Negative page number returns HTTP 400 Bad Request")
    void negativePageReturns400() throws Exception {
        mockMvc.perform(get("/api/movies?page=-1")
                        .with(customerAuth()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("Validation: Zero or negative size returns HTTP 400 Bad Request")
    void nonPositiveSizeReturns400() throws Exception {
        mockMvc.perform(get("/api/movies?size=0")
                        .with(customerAuth()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        mockMvc.perform(get("/api/movies?size=-10")
                        .with(customerAuth()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("Validation: Size exceeding 100 returns HTTP 400 Bad Request")
    void oversizedPageReturns400() throws Exception {
        mockMvc.perform(get("/api/movies?size=101")
                        .with(customerAuth()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("Validation: Invalid sort property returns HTTP 400 Bad Request")
    void invalidSortPropertyReturns400() throws Exception {
        mockMvc.perform(get("/api/movies?sortBy=unrecognizedField")
                        .with(customerAuth()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("Validation: Invalid sort direction returns HTTP 400 Bad Request")
    void invalidSortDirectionReturns400() throws Exception {
        mockMvc.perform(get("/api/movies?sortDir=diagonal")
                        .with(customerAuth()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }
}
