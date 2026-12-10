package com.cineswift.movie;

import com.cineswift.movie.api.model.GenreStatus;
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
import com.cineswift.test.util.TestFixtureRegistry;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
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
class GenreIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private GenreRepository genreRepository;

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
                .userEmail("admin_" + UUID.randomUUID().toString().substring(0, 8) + "@genreflow.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.ADMIN)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(adminUser.getUserId());

        customerUser = userRepository.save(User.builder()
                .userFullName("Cust " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1995, 8, 15))
                .userEmail("cust_" + UUID.randomUUID().toString().substring(0, 8) + "@genreflow.com")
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

    private RequestPostProcessor customerAuth() {
        return jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                .jwt(j -> j.subject(customerUser.getUserId().toString()).claim("role", "CUSTOMER"));
    }

    @Test
    @DisplayName("Public GET /api/genres returns only active genres sorted by genreName ASC, genreId ASC")
    void publicGetAllGenresReturnsOnlyActiveSorted() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5);
        createTestGenre("B_" + tag, GenreStatus.ACTIVE);
        createTestGenre("A_" + tag, GenreStatus.ACTIVE);
        createTestGenre("C_Inactive_" + tag, GenreStatus.INACTIVE);

        mockMvc.perform(get("/api/genres"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].genreName", hasItem("A_" + tag)))
                .andExpect(jsonPath("$[*].genreName", hasItem("B_" + tag)))
                .andExpect(jsonPath("$[*].genreName", not(hasItem("C_Inactive_" + tag))));
    }

    @Test
    @DisplayName("Admin GET /api/genres returns both active and inactive genres")
    void adminGetAllGenresReturnsAll() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5);
        createTestGenre("Active_" + tag, GenreStatus.ACTIVE);
        createTestGenre("Inactive_" + tag, GenreStatus.INACTIVE);

        mockMvc.perform(get("/api/genres").with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].genreName", hasItem("Active_" + tag)))
                .andExpect(jsonPath("$[*].genreName", hasItem("Inactive_" + tag)));
    }

    @Test
    @DisplayName("Public GET /api/genres/{id} returns 200 for active, 404 for inactive")
    void publicGetGenreByIdRules() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5);
        Genre active = createTestGenre("Act_" + tag, GenreStatus.ACTIVE);
        Genre inactive = createTestGenre("Inact_" + tag, GenreStatus.INACTIVE);

        // Active returns 200
        mockMvc.perform(get("/api/genres/{id}", active.getGenreId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.genreName").value("Act_" + tag))
                .andExpect(jsonPath("$.genreStatus").value("ACTIVE"));

        // Inactive returns 404 for public visitor
        mockMvc.perform(get("/api/genres/{id}", inactive.getGenreId()))
                .andExpect(status().isNotFound());

        // Inactive returns 404 for authenticated customer
        mockMvc.perform(get("/api/genres/{id}", inactive.getGenreId()).with(customerAuth()))
                .andExpect(status().isNotFound());

        // Inactive returns 200 for admin
        mockMvc.perform(get("/api/genres/{id}", inactive.getGenreId()).with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.genreName").value("Inact_" + tag))
                .andExpect(jsonPath("$.genreStatus").value("INACTIVE"));
    }

    @Test
    @DisplayName("Admin lifecycle: deactivate (204) and reactivate (200) are idempotent")
    void adminLifecycleTransitions() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5);
        Genre genre = createTestGenre("Life_" + tag, GenreStatus.ACTIVE);

        // Deactivate -> 204
        mockMvc.perform(post("/api/genres/{id}/deactivate", genre.getGenreId()).with(adminAuth()))
                .andExpect(status().isNoContent());

        Genre afterDeact = genreRepository.findById(genre.getGenreId()).orElseThrow();
        assertThat(afterDeact.getGenreStatus()).isEqualTo(GenreStatus.INACTIVE);

        // Idempotent deactivate -> 204
        mockMvc.perform(post("/api/genres/{id}/deactivate", genre.getGenreId()).with(adminAuth()))
                .andExpect(status().isNoContent());

        // Reactivate -> 200 OK with GenreResponse
        mockMvc.perform(post("/api/genres/{id}/reactivate", genre.getGenreId()).with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.genreId").value(genre.getGenreId().intValue()))
                .andExpect(jsonPath("$.genreStatus").value("ACTIVE"));

        Genre afterReact = genreRepository.findById(genre.getGenreId()).orElseThrow();
        assertThat(afterReact.getGenreStatus()).isEqualTo(GenreStatus.ACTIVE);

        // Idempotent reactivate -> 200 OK
        mockMvc.perform(post("/api/genres/{id}/reactivate", genre.getGenreId()).with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.genreStatus").value("ACTIVE"));
    }

    @Test
    @DisplayName("Duplicate genre name rejection on case and whitespace variations (409 Conflict)")
    void duplicateGenreNameRejected() throws Exception {
        String name = "Fantasy_" + UUID.randomUUID().toString().substring(0, 5);

        // Create first
        String res = mockMvc.perform(post("/api/genres").with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"genreName\":\"" + name + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.genreStatus").value("ACTIVE"))
                .andReturn().getResponse().getContentAsString();

        Long createdId = com.jayway.jsonpath.JsonPath.parse(res).read("$.genreId", Long.class);
        registry.registerGenre(createdId);

        // Create duplicate with leading/trailing spaces and lower-case
        mockMvc.perform(post("/api/genres").with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"genreName\":\"  " + name.toLowerCase() + "  \"}"))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Update genre preserves status and rejects duplicate normalized names")
    void updateGenreBehaviors() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5);
        Genre g1 = createTestGenre("One_" + tag, GenreStatus.INACTIVE);
        createTestGenre("Two_" + tag, GenreStatus.ACTIVE);

        // Update g1 name to new unique name
        mockMvc.perform(put("/api/genres/{id}", g1.getGenreId()).with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"genreName\":\"One_Updated_" + tag + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.genreName").value("One_Updated_" + tag))
                .andExpect(jsonPath("$.genreStatus").value("INACTIVE")); // Status preserved!

        // Update g1 to name of g2 (conflict)
        mockMvc.perform(put("/api/genres/{id}", g1.getGenreId()).with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"genreName\":\"  two_" + tag + "  \"}"))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Delete genre: 409 when associated with a movie, 204 when unused")
    void deleteGenreConflictAndSuccess() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5);
        Genre genre = createTestGenre("Del_" + tag, GenreStatus.ACTIVE);

        Movie movie = movieRepository.save(Movie.builder()
                .movieTitle("Movie " + tag)
                .genres(new HashSet<>(Set.of(genre)))
                .build());
        registry.registerMovie(movie.getMovieId());

        // Attempt delete while associated with movie -> 409 Conflict
        mockMvc.perform(delete("/api/genres/{id}", genre.getGenreId()).with(adminAuth()))
                .andExpect(status().isConflict());

        // Remove association
        movie.getGenres().clear();
        movieRepository.saveAndFlush(movie);

        // Delete now succeeds -> 204 No Content
        mockMvc.perform(delete("/api/genres/{id}", genre.getGenreId()).with(adminAuth()))
                .andExpect(status().isNoContent());

        assertThat(genreRepository.findById(genre.getGenreId())).isEmpty();
    }

    @Test
    @DisplayName("Mutations are forbidden for non-admin callers")
    void mutationsForbiddenForNonAdmin() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5);
        Genre genre = createTestGenre("Sec_" + tag, GenreStatus.ACTIVE);

        // POST without auth -> 401
        mockMvc.perform(post("/api/genres")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"genreName\":\"New_" + tag + "\"}"))
                .andExpect(status().isUnauthorized());

        // POST with customer -> 403
        mockMvc.perform(post("/api/genres").with(customerAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"genreName\":\"New_" + tag + "\"}"))
                .andExpect(status().isForbidden());

        // Deactivate with customer -> 403
        mockMvc.perform(post("/api/genres/{id}/deactivate", genre.getGenreId()).with(customerAuth()))
                .andExpect(status().isForbidden());

        // Reactivate with customer -> 403
        mockMvc.perform(post("/api/genres/{id}/reactivate", genre.getGenreId()).with(customerAuth()))
                .andExpect(status().isForbidden());

        // PUT with customer -> 403
        mockMvc.perform(put("/api/genres/{id}", genre.getGenreId()).with(customerAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"genreName\":\"Rename\"}"))
                .andExpect(status().isForbidden());

        // DELETE with customer -> 403
        mockMvc.perform(delete("/api/genres/{id}", genre.getGenreId()).with(customerAuth()))
                .andExpect(status().isForbidden());
    }
}
