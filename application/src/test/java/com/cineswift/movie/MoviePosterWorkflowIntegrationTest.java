package com.cineswift.movie;

import com.cineswift.movie.api.dto.CreateMovieRequest;
import com.cineswift.movie.api.dto.MovieResponse;
import com.cineswift.movie.api.dto.UpdateMovieRequest;
import com.cineswift.movie.api.model.MovieStatus;
import com.cineswift.movie.internal.cloudinary.CloudinaryStorageClient;
import com.cineswift.movie.internal.model.Movie;
import com.cineswift.movie.internal.model.MoviePoster;
import com.cineswift.movie.internal.repository.MoviePosterRepository;
import com.cineswift.movie.internal.repository.MovieRepository;
import com.cineswift.movie.internal.service.MovieServiceImpl;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class MoviePosterWorkflowIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CloudinaryStorageClient cloudinaryStorageClient;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private MoviePosterRepository moviePosterRepository;

    @Autowired
    private MovieServiceImpl movieService;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();
        when(cloudinaryStorageClient.isEnabled()).thenReturn(true);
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
                .jwt(j -> j.subject("1").claim("role", "ADMIN"));
    }

    private Movie createAndRegisterMovie(String titleSuffix) {
        Movie movie = Movie.builder()
                .movieTitle("Workflow Movie " + titleSuffix)
                .movieDescription("Testing movie poster workflow")
                .movieStatus(MovieStatus.ACTIVE)
                .build();
        Movie saved = movieRepository.save(movie);
        registry.registerMovie(saved.getMovieId());
        return saved;
    }

    @Test
    @DisplayName("Movie deletion triggers after-commit deletion of Cloudinary posters; external posters need no remote deletion")
    void deleteMovieCleansUpCloudinaryAssetsAfterCommit() throws Exception {
        Movie movie = createAndRegisterMovie(UUID.randomUUID().toString().substring(0, 6));

        MoviePoster cloudPoster1 = MoviePoster.builder()
                .movie(movie)
                .posterUrl("https://res.cloudinary.com/test/image/upload/c1")
                .cloudinaryPublicId("c1")
                .build();
        moviePosterRepository.save(cloudPoster1);

        MoviePoster cloudPoster2 = MoviePoster.builder()
                .movie(movie)
                .posterUrl("https://res.cloudinary.com/test/image/upload/c2")
                .cloudinaryPublicId("c2")
                .build();
        moviePosterRepository.save(cloudPoster2);

        MoviePoster extPoster = MoviePoster.builder()
                .movie(movie)
                .posterUrl("https://cdn.external.com/ext.jpg")
                .build();
        moviePosterRepository.save(extPoster);

        mockMvc.perform(delete("/api/movies/{id}", movie.getMovieId())
                        .with(adminAuth()))
                .andExpect(status().isNoContent());

        // Verify DB records are gone
        assertThat(movieRepository.existsById(movie.getMovieId())).isFalse();
        assertThat(moviePosterRepository.existsById(cloudPoster1.getPosterId())).isFalse();
        assertThat(moviePosterRepository.existsById(cloudPoster2.getPosterId())).isFalse();
        assertThat(moviePosterRepository.existsById(extPoster.getPosterId())).isFalse();

        // Verify remote deletion was triggered for Cloudinary assets only
        verify(cloudinaryStorageClient).deleteImage(eq("c1"));
        verify(cloudinaryStorageClient).deleteImage(eq("c2"));
        verify(cloudinaryStorageClient, never()).deleteImage(eq("https://cdn.external.com/ext.jpg"));
    }

    @Test
    @DisplayName("Movie deactivation preserves all posters completely untouched")
    void deactivateMoviePreservesPosters() throws Exception {
        Movie movie = createAndRegisterMovie(UUID.randomUUID().toString().substring(0, 6));

        MoviePoster cloudPoster = MoviePoster.builder()
                .movie(movie)
                .posterUrl("https://res.cloudinary.com/test/image/upload/preserve_me")
                .cloudinaryPublicId("preserve_me")
                .build();
        moviePosterRepository.save(cloudPoster);

        MoviePoster extPoster = MoviePoster.builder()
                .movie(movie)
                .posterUrl("https://cdn.external.com/preserve_ext.jpg")
                .build();
        moviePosterRepository.save(extPoster);

        mockMvc.perform(post("/api/movies/{id}/deactivate", movie.getMovieId())
                        .with(adminAuth()))
                .andExpect(status().isNoContent());

        Movie deactivated = movieRepository.findById(movie.getMovieId()).orElseThrow();
        assertThat(deactivated.getMovieStatus()).isEqualTo(MovieStatus.INACTIVE);

        // Posters must be preserved untouched
        assertThat(moviePosterRepository.existsById(cloudPoster.getPosterId())).isTrue();
        assertThat(moviePosterRepository.existsById(extPoster.getPosterId())).isTrue();
        verify(cloudinaryStorageClient, never()).deleteImage(any());
    }

    @Test
    @DisplayName("Legacy CreateMovieRequest with posterUrls creates external MoviePoster records")
    void legacyCreateMovieRequestWithPosterUrls() {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        CreateMovieRequest request = new CreateMovieRequest();
        request.setMovieTitle("Legacy Create " + suffix);
        request.setPosterUrls(Set.of("https://cdn.external.com/poster1.jpg", "https://cdn.external.com/poster2.jpg"));

        MovieResponse response = movieService.createMovie(request);
        registry.registerMovie(response.getMovieId());

        assertThat(response.getPosterUrls()).hasSize(2);
        List<MoviePoster> dbPosters = moviePosterRepository.findByMovieMovieIdOrderByPosterIdAsc(response.getMovieId());
        assertThat(dbPosters).hasSize(2);
        for (MoviePoster poster : dbPosters) {
            assertThat(poster.getCloudinaryPublicId()).isNull();
            assertThat(poster.getPosterUrl()).startsWith("https://cdn.external.com/");
        }
    }

    @Test
    @DisplayName("Legacy UpdateMovieRequest with posterUrls replaces URLs and cleans up removed Cloudinary assets")
    void legacyUpdateMovieRequestWithPosterUrlsReplacesAndCleansUp() {
        Movie movie = createAndRegisterMovie(UUID.randomUUID().toString().substring(0, 6));

        MoviePoster cloudPoster = MoviePoster.builder()
                .movie(movie)
                .posterUrl("https://res.cloudinary.com/test/image/upload/legacy_replace_target")
                .cloudinaryPublicId("legacy_replace_target")
                .build();
        moviePosterRepository.save(cloudPoster);

        MoviePoster extPoster = MoviePoster.builder()
                .movie(movie)
                .posterUrl("https://cdn.external.com/old_ext.jpg")
                .build();
        moviePosterRepository.save(extPoster);

        UpdateMovieRequest request = new UpdateMovieRequest();
        request.setPosterUrls(Set.of("https://cdn.external.com/new_ext.jpg"));

        MovieResponse response = movieService.updateMovie(movie.getMovieId(), request);

        assertThat(response.getPosterUrls()).containsExactly("https://cdn.external.com/new_ext.jpg");
        assertThat(moviePosterRepository.existsById(cloudPoster.getPosterId())).isFalse();
        assertThat(moviePosterRepository.existsById(extPoster.getPosterId())).isFalse();

        // Verify removed Cloudinary asset was deleted after commit
        verify(cloudinaryStorageClient).deleteImage(eq("legacy_replace_target"));
    }

    @Test
    @DisplayName("Legacy UpdateMovieRequest with null posterUrls preserves all existing posters")
    void legacyUpdateMovieRequestWithNullPosterUrlsPreservesPosters() {
        Movie movie = createAndRegisterMovie(UUID.randomUUID().toString().substring(0, 6));

        MoviePoster cloudPoster = MoviePoster.builder()
                .movie(movie)
                .posterUrl("https://res.cloudinary.com/test/image/upload/keep_me")
                .cloudinaryPublicId("keep_me")
                .build();
        moviePosterRepository.save(cloudPoster);

        UpdateMovieRequest request = new UpdateMovieRequest();
        request.setMovieTitle("Updated Title Only");
        request.setPosterUrls(null); // null means do not update posters

        MovieResponse response = movieService.updateMovie(movie.getMovieId(), request);

        assertThat(response.getMovieTitle()).isEqualTo("Updated Title Only");
        assertThat(response.getPosterUrls()).containsExactly("https://res.cloudinary.com/test/image/upload/keep_me");
        assertThat(moviePosterRepository.existsById(cloudPoster.getPosterId())).isTrue();
        verify(cloudinaryStorageClient, never()).deleteImage(any());
    }

    @Test
    @DisplayName("MovieResponse preserves posterUrls in stable posterId ASC order")
    void movieResponsePreservesPosterUrlsInStablePosterIdAscOrder() throws Exception {
        Movie movie = createAndRegisterMovie(UUID.randomUUID().toString().substring(0, 6));

        MoviePoster p1 = MoviePoster.builder().movie(movie).posterUrl("https://cdn.external.com/1.jpg").build();
        moviePosterRepository.save(p1);

        MoviePoster p2 = MoviePoster.builder().movie(movie).posterUrl("https://cdn.external.com/2.jpg").build();
        moviePosterRepository.save(p2);

        MoviePoster p3 = MoviePoster.builder().movie(movie).posterUrl("https://cdn.external.com/3.jpg").build();
        moviePosterRepository.save(p3);

        mockMvc.perform(get("/api/movies/{id}", movie.getMovieId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.posterUrls[0]").value("https://cdn.external.com/1.jpg"))
                .andExpect(jsonPath("$.posterUrls[1]").value("https://cdn.external.com/2.jpg"))
                .andExpect(jsonPath("$.posterUrls[2]").value("https://cdn.external.com/3.jpg"));
    }
}
