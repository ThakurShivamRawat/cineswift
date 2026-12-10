package com.cineswift.movie;

import com.cineswift.movie.api.model.GenreStatus;
import com.cineswift.movie.api.model.MovieStatus;
import com.cineswift.movie.internal.model.Genre;
import com.cineswift.movie.internal.model.Movie;
import com.cineswift.movie.internal.repository.GenreRepository;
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
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import com.cineswift.test.util.TestFixtureRegistry;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class MovieGenreIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private GenreRepository genreRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;

    private User adminUser;

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();

        adminUser = userRepository.save(User.builder()
                .userFullName("Admin " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1985, 5, 20))
                .userEmail("admin_" + UUID.randomUUID().toString().substring(0, 8) + "@moviegenreflow.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.ADMIN)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(adminUser.getUserId());
    }

    @AfterEach
    void tearDown() {
        registry.cleanUp();
    }

    private Genre createTestGenre(String name, GenreStatus status) {
        Genre g = genreRepository.save(Genre.builder().genreName(name).genreStatus(status).build());
        registry.registerGenre(g.getGenreId());
        return g;
    }

    private RequestPostProcessor adminAuth() {
        return jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))
                .jwt(j -> j.subject(adminUser.getUserId().toString()).claim("role", "ADMIN"));
    }

    @Test
    @DisplayName("Movie creation rejects inactive genres with 409 Conflict")
    void createMovieRejectsInactiveGenre() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5);
        Genre inactiveGenre = createTestGenre("InactGen_" + tag, GenreStatus.INACTIVE);

        String payload = """
                {
                    "movieTitle": "Movie With Inactive Genre %s",
                    "genreIds": [%d]
                }
                """.formatted(tag, inactiveGenre.getGenreId());

        mockMvc.perform(post("/api/movies").with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Movie update permits retaining existing inactive genre, but rejects newly adding an inactive genre")
    void updateMovieInactiveGenreRules() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5);
        Genre genreA = createTestGenre("GenreA_" + tag, GenreStatus.ACTIVE);
        Genre genreB = createTestGenre("GenreB_" + tag, GenreStatus.ACTIVE);

        Movie movie = movieRepository.save(Movie.builder()
                .movieTitle("Movie " + tag)
                .genres(new HashSet<>(Set.of(genreA)))
                .movieStatus(MovieStatus.ACTIVE)
                .build());
        registry.registerMovie(movie.getMovieId());

        // Deactivate genreA (already associated) and genreB (not associated)
        genreA.setGenreStatus(GenreStatus.INACTIVE);
        genreRepository.saveAndFlush(genreA);

        genreB.setGenreStatus(GenreStatus.INACTIVE);
        genreRepository.saveAndFlush(genreB);

        // Update movie retaining genreA -> SUCCEEDS
        String retainPayload = """
                {
                    "movieTitle": "Updated Title %s",
                    "genreIds": [%d]
                }
                """.formatted(tag, genreA.getGenreId());

        mockMvc.perform(put("/api/movies/{id}", movie.getMovieId()).with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(retainPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.movieTitle").value("Updated Title " + tag));

        // Attempting to newly add genreB (inactive, not associated) -> 409 Conflict
        String newInactivePayload = """
                {
                    "genreIds": [%d, %d]
                }
                """.formatted(genreA.getGenreId(), genreB.getGenreId());

        mockMvc.perform(put("/api/movies/{id}", movie.getMovieId()).with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(newInactivePayload))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Public responses filter out inactive genre labels while admins see all, preserving movie_genre associations")
    void genreLabelVisibilityRules() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5);
        Genre activeGenre = createTestGenre("ActiveG_" + tag, GenreStatus.ACTIVE);
        Genre inactiveGenre = createTestGenre("InactiveG_" + tag, GenreStatus.INACTIVE);

        Movie movie = movieRepository.save(Movie.builder()
                .movieTitle("Visibility Movie " + tag)
                .movieStatus(MovieStatus.ACTIVE)
                .genres(new HashSet<>(Set.of(activeGenre, inactiveGenre)))
                .build());
        registry.registerMovie(movie.getMovieId());

        // Public detail: only active genre visible
        mockMvc.perform(get("/api/movies/{id}", movie.getMovieId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.genres", hasSize(1)))
                .andExpect(jsonPath("$.genres[0].genreName").value("ActiveG_" + tag));

        // Admin detail: both active and inactive genres visible
        mockMvc.perform(get("/api/movies/{id}", movie.getMovieId()).with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.genres", hasSize(2)))
                .andExpect(jsonPath("$.genres[*].genreName", hasItem("ActiveG_" + tag)))
                .andExpect(jsonPath("$.genres[*].genreName", hasItem("InactiveG_" + tag)));

        // Public list: only active genre visible
        mockMvc.perform(get("/api/movies").param("sortBy", "movieId").param("sortDir", "desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.movieId == " + movie.getMovieId() + ")].genres[*].genreName", hasItem("ActiveG_" + tag)))
                .andExpect(jsonPath("$.content[?(@.movieId == " + movie.getMovieId() + ")].genres[*].genreName", not(hasItem("InactiveG_" + tag))));

        // Admin list: both visible
        mockMvc.perform(get("/api/movies").param("sortBy", "movieId").param("sortDir", "desc").with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.movieId == " + movie.getMovieId() + ")].genres[*].genreName", hasItem("ActiveG_" + tag)))
                .andExpect(jsonPath("$.content[?(@.movieId == " + movie.getMovieId() + ")].genres[*].genreName", hasItem("InactiveG_" + tag)));

        // Verify underlying database table movie_genre still has both rows intact
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM movie_genre WHERE movie_id = ?",
                Integer.class,
                movie.getMovieId());
        assertThat(count).isEqualTo(2);
    }

    @Test
    @DisplayName("Movie filtering by genreId: public rejects inactive with 404, admin allows inactive")
    void movieFilteringByGenreId() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5);
        Genre activeG = createTestGenre("ActFilter_" + tag, GenreStatus.ACTIVE);
        Genre inactiveG = createTestGenre("InactFilter_" + tag, GenreStatus.INACTIVE);

        Movie movieA = movieRepository.save(Movie.builder()
                .movieTitle("Movie A " + tag)
                .movieStatus(MovieStatus.ACTIVE)
                .genres(new HashSet<>(Set.of(activeG)))
                .build());
        registry.registerMovie(movieA.getMovieId());

        Movie movieB = movieRepository.save(Movie.builder()
                .movieTitle("Movie B " + tag)
                .movieStatus(MovieStatus.ACTIVE)
                .genres(new HashSet<>(Set.of(inactiveG)))
                .build());
        registry.registerMovie(movieB.getMovieId());

        // Public filter by active genre -> 200 with movieA only
        mockMvc.perform(get("/api/movies").param("genreId", activeG.getGenreId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].movieId", hasItem(movieA.getMovieId().intValue())))
                .andExpect(jsonPath("$.content[*].movieId", not(hasItem(movieB.getMovieId().intValue()))));

        // Public filter by inactive genre -> 404 Not Found
        mockMvc.perform(get("/api/movies").param("genreId", inactiveG.getGenreId().toString()))
                .andExpect(status().isNotFound());

        // Admin filter by inactive genre -> 200 OK with movieB
        mockMvc.perform(get("/api/movies")
                        .param("genreId", inactiveG.getGenreId().toString())
                        .with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].movieId", hasItem(movieB.getMovieId().intValue())));

        // Filter by non-existent genre -> 404 Not Found
        mockMvc.perform(get("/api/movies").param("genreId", "999999"))
                .andExpect(status().isNotFound());
    }
}
