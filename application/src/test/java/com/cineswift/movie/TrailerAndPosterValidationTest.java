package com.cineswift.movie;

import com.cineswift.movie.api.model.MovieStatus;
import com.cineswift.movie.internal.job.MovieTrailerPruningJob;
import com.cineswift.movie.internal.model.Movie;
import com.cineswift.movie.internal.repository.MovieRepository;
import com.cineswift.movie.internal.service.YouTubeTrailerService;
import com.cineswift.movie.internal.validation.PosterUrlValidator;
import com.cineswift.movie.internal.validation.YouTubeTrailerValidator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import com.cineswift.test.util.TestFixtureRegistry;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@SpringBootTest(properties = {
        "cineswift.poster.allowed-hosts=images.cineswift.com,cineswift-posters.s3.amazonaws.com",
        "cineswift.poster.cloudinary.cloud-name=cineswift-media"
})
class TrailerAndPosterValidationTest {

    @Autowired
    private PosterUrlValidator posterUrlValidator;

    @Autowired
    private YouTubeTrailerValidator youtubeTrailerValidator;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private com.cineswift.movie.api.service.MovieService movieService;

    @MockitoBean
    private YouTubeTrailerService mockYouTubeTrailerService;

    @Autowired
    private MovieTrailerPruningJob movieTrailerPruningJob;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();
    }

    @AfterEach
    void tearDown() {
        registry.cleanUp();
    }

    @Test
    @DisplayName("Poster validation: Approved S3 and Cloudinary URLs succeed without requiring file extensions")
    void posterUrlValidationApprovedHosts() {
        // In application.properties:
        // cineswift.poster.allowed-hosts=images.cineswift.com,cineswift-posters.s3.amazonaws.com
        // cineswift.poster.cloudinary.cloud-name=cineswift-media

        List<String> validPosters = List.of(
                "https://images.cineswift.com/posters/movie1.jpg",
                "https://cineswift-posters.s3.amazonaws.com/uploads/poster1",
                "https://res.cloudinary.com/cineswift-media/image/upload/v1234567/sample.png",
                "https://res.cloudinary.com/cineswift-media/image/upload/c_scale,w_500/sample"
        );

        posterUrlValidator.validatePosterUrls(validPosters);
    }

    @Test
    @DisplayName("Poster validation: Rejects non-HTTPS, unapproved hosts, and mismatched Cloudinary cloud names")
    void posterUrlValidationRejections() {
        // 1. Non-HTTPS
        assertThatThrownBy(() -> posterUrlValidator.validatePosterUrls(List.of(
                "http://images.cineswift.com/posters/movie1.jpg"
        ))).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("HTTPS");

        // 2. Unapproved host
        assertThatThrownBy(() -> posterUrlValidator.validatePosterUrls(List.of(
                "https://unapproved-bucket.s3.amazonaws.com/image.jpg"
        ))).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not approved");

        // 3. Mismatched Cloudinary account
        assertThatThrownBy(() -> posterUrlValidator.validatePosterUrls(List.of(
                "https://res.cloudinary.com/attacker-account/image/upload/v123/evil.jpg"
        ))).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("does not match configured cloud name");
    }

    @Test
    @DisplayName("Poster validation: Unconfigured whitelist fails fast with IllegalStateException")
    void posterValidationFailsFastWhenUnconfigured() {
        PosterUrlValidator unconfiguredValidator = new PosterUrlValidator("", "");

        assertThatThrownBy(() -> unconfiguredValidator.validatePosterUrls(List.of("https://some-host.com/image.jpg")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Poster storage is not configured");
    }

    @Test
    @DisplayName("YouTube URL parsing: Extracts 11-char ID from watch, short, shorts, and embed URLs")
    void youtubeUrlParsingSupportedFormats() {
        String videoId = "dQw4w9WgXcQ";

        assertThat(youtubeTrailerValidator.extractVideoId("https://www.youtube.com/watch?v=" + videoId)).isEqualTo(videoId);
        assertThat(youtubeTrailerValidator.extractVideoId("https://youtube.com/watch?v=" + videoId + "&feature=share")).isEqualTo(videoId);
        assertThat(youtubeTrailerValidator.extractVideoId("https://youtu.be/" + videoId)).isEqualTo(videoId);
        assertThat(youtubeTrailerValidator.extractVideoId("https://www.youtube.com/shorts/" + videoId)).isEqualTo(videoId);
        assertThat(youtubeTrailerValidator.extractVideoId("https://www.youtube.com/embed/" + videoId)).isEqualTo(videoId);
    }

    @Test
    @DisplayName("YouTube URL parsing: Rejects non-HTTPS, invalid hosts, and malformed IDs")
    void youtubeUrlParsingRejections() {
        // Non-HTTPS
        assertThatThrownBy(() -> youtubeTrailerValidator.extractVideoId("http://www.youtube.com/watch?v=dQw4w9WgXcQ"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("HTTPS");

        // Non-YouTube host
        assertThatThrownBy(() -> youtubeTrailerValidator.extractVideoId("https://vimeo.com/12345678901"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not a supported YouTube domain");

        // Invalid video ID length
        assertThatThrownBy(() -> youtubeTrailerValidator.extractVideoId("https://www.youtube.com/watch?v=short"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported YouTube trailer URL format");
    }

    @Test
    @DisplayName("YouTube URL normalization: Canonicalizes to canonical watch URLs deduplicated by video ID")
    void youtubeUrlNormalizationAndDeduplication() {
        String videoId1 = "dQw4w9WgXcQ";
        String videoId2 = "L_LUpnjgPso";

        Set<String> normalized = youtubeTrailerValidator.normalizeAndDeduplicate(List.of(
                "https://www.youtube.com/watch?v=" + videoId1,
                "https://youtu.be/" + videoId1,
                "https://www.youtube.com/embed/" + videoId1,
                "https://youtu.be/" + videoId2
        ));

        assertThat(normalized).containsExactly(
                "https://www.youtube.com/watch?v=" + videoId1,
                "https://www.youtube.com/watch?v=" + videoId2
        );
    }

    @Test
    @DisplayName("Daily trailer pruning: Confirmed unavailable trailers are pruned; transient errors preserve data")
    void dailyTrailerPruningJobRemovesUnavailableTrailers() {
        String availableVideoId = "dQw4w9WgXcQ";
        String deadVideoId = "DEADBEEF123";

        String validUrl = "https://www.youtube.com/watch?v=" + availableVideoId;
        String deadUrl = "https://www.youtube.com/watch?v=" + deadVideoId;

        Set<String> trailers = new HashSet<>();
        trailers.add(validUrl);
        trailers.add(deadUrl);

        Movie movie = movieRepository.save(Movie.builder()
                .movieTitle("Pruning Test Movie " + UUID.randomUUID())
                .movieDescription("Pruning test description")
                .movieStatus(MovieStatus.ACTIVE)
                .trailerUrls(trailers)
                .build());
        registry.registerMovie(movie.getMovieId());

        // Mock external service: only deadVideoId is confirmed unavailable
        when(mockYouTubeTrailerService.findConfirmedUnavailableVideoIds(any()))
                .thenReturn(Set.of(deadVideoId));

        // Execute scheduled pruning job
        movieTrailerPruningJob.pruneUnavailableTrailers();

        // Verify movie in database: deadUrl was removed, validUrl remains
        com.cineswift.movie.api.dto.MovieResponse refreshed = movieService.getMovieById(movie.getMovieId());
        assertThat(refreshed.getTrailerUrls()).contains(validUrl);
        assertThat(refreshed.getTrailerUrls()).doesNotContain(deadUrl);

        // When external service returns empty (e.g. transient failure or fail-open), trailers are preserved
        when(mockYouTubeTrailerService.findConfirmedUnavailableVideoIds(any()))
                .thenReturn(Set.of());

        movieTrailerPruningJob.pruneUnavailableTrailers();

        refreshed = movieService.getMovieById(movie.getMovieId());
        assertThat(refreshed.getTrailerUrls()).contains(validUrl);
    }
}
