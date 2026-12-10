package com.cineswift.movie;

import com.cineswift.movie.api.model.MovieStatus;
import com.cineswift.movie.internal.cloudinary.CloudinaryConfig;
import com.cineswift.movie.internal.cloudinary.CloudinaryProperties;
import com.cineswift.movie.internal.cloudinary.CloudinaryStorageClient;
import com.cineswift.movie.internal.cloudinary.DisabledCloudinaryStorageClient;
import com.cineswift.movie.internal.cloudinary.RealCloudinaryStorageClient;
import com.cineswift.movie.internal.model.Movie;
import com.cineswift.movie.internal.model.MoviePoster;
import com.cineswift.movie.internal.repository.MoviePosterRepository;
import com.cineswift.movie.internal.repository.MovieRepository;
import com.cineswift.test.util.TestFixtureRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(classes = com.cineswift.Application.class)
@AutoConfigureMockMvc
class CloudinaryConfigurationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CloudinaryStorageClient cloudinaryStorageClient;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private MoviePosterRepository moviePosterRepository;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();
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

    private byte[] createTestJpeg() throws IOException {
        BufferedImage image = new BufferedImage(100, 100, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(image, "jpg", baos);
        return baos.toByteArray();
    }

    private Movie createAndRegisterMovie(String titleSuffix) {
        Movie movie = Movie.builder()
                .movieTitle("Disabled Config Movie " + titleSuffix)
                .movieDescription("Testing disabled configuration guards")
                .movieStatus(MovieStatus.ACTIVE)
                .build();
        Movie saved = movieRepository.save(movie);
        registry.registerMovie(saved.getMovieId());
        return saved;
    }

    @Configuration
    @EnableConfigurationProperties(CloudinaryProperties.class)
    static class TestCloudinaryContextConfig {
        @org.springframework.context.annotation.Bean
        public CloudinaryConfig cloudinaryConfig(CloudinaryProperties properties) {
            return new CloudinaryConfig(properties);
        }

        @org.springframework.context.annotation.Bean
        public CloudinaryStorageClient testCloudinaryStorageClient(CloudinaryConfig config) {
            return config.cloudinaryStorageClient();
        }
    }

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(TestCloudinaryContextConfig.class);

    @Test
    @DisplayName("Verify Cloudinary is disabled by default in test environment")
    void verifyCloudinaryDisabledByDefault() {
        assertThat(cloudinaryStorageClient.isEnabled()).isFalse();
    }

    // --- Scenario 1: enabled=false regardless of credential availability ---

    @Test
    @DisplayName("Scenario 1: enabled=false without credentials starts successfully and registers DisabledCloudinaryStorageClient")
    void scenario1_disabledWithoutCredentials() {
        CloudinaryProperties props = new CloudinaryProperties();
        props.setEnabled(false);
        // All credentials null

        CloudinaryConfig config = new CloudinaryConfig(props);
        CloudinaryStorageClient client = config.cloudinaryStorageClient();

        assertThat(client).isInstanceOf(DisabledCloudinaryStorageClient.class);
        assertThat(client.isEnabled()).isFalse();

        contextRunner.withPropertyValues("cineswift.poster.cloudinary.enabled=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(CloudinaryStorageClient.class);
                    CloudinaryStorageClient ctxClient = context.getBean(CloudinaryStorageClient.class);
                    assertThat(ctxClient).isInstanceOf(DisabledCloudinaryStorageClient.class);
                    assertThat(ctxClient.isEnabled()).isFalse();
                });
    }

    @Test
    @DisplayName("Scenario 1: enabled=false with all credentials present still starts and registers DisabledCloudinaryStorageClient")
    void scenario1_disabledWithCredentialsPresent() {
        CloudinaryProperties props = new CloudinaryProperties();
        props.setEnabled(false);
        props.setCloudName("sample-cloud");
        props.setApiKey("sample-key");
        props.setApiSecret("sample-secret");

        CloudinaryConfig config = new CloudinaryConfig(props);
        CloudinaryStorageClient client = config.cloudinaryStorageClient();

        assertThat(client).isInstanceOf(DisabledCloudinaryStorageClient.class);
        assertThat(client.isEnabled()).isFalse();

        contextRunner.withPropertyValues(
                "cineswift.poster.cloudinary.enabled=false",
                "cineswift.poster.cloudinary.cloud-name=sample-cloud",
                "cineswift.poster.cloudinary.api-key=sample-key",
                "cineswift.poster.cloudinary.api-secret=sample-secret"
        ).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(CloudinaryStorageClient.class);
            CloudinaryStorageClient ctxClient = context.getBean(CloudinaryStorageClient.class);
            assertThat(ctxClient).isInstanceOf(DisabledCloudinaryStorageClient.class);
            assertThat(ctxClient.isEnabled()).isFalse();
        });
    }

    // --- Scenario 2: enabled=true and all three credentials are present ---

    @Test
    @DisplayName("Scenario 2: enabled=true with all credentials registers RealCloudinaryStorageClient")
    void scenario2_enabledWithAllCredentials() {
        CloudinaryProperties props = new CloudinaryProperties();
        props.setEnabled(true);
        props.setCloudName("sample-cloud");
        props.setApiKey("sample-key");
        props.setApiSecret("sample-secret");

        CloudinaryConfig config = new CloudinaryConfig(props);
        CloudinaryStorageClient client = config.cloudinaryStorageClient();

        assertThat(client).isInstanceOf(RealCloudinaryStorageClient.class);
        assertThat(client.isEnabled()).isTrue();

        contextRunner.withPropertyValues(
                "cineswift.poster.cloudinary.enabled=true",
                "cineswift.poster.cloudinary.cloud-name=sample-cloud",
                "cineswift.poster.cloudinary.api-key=sample-key",
                "cineswift.poster.cloudinary.api-secret=sample-secret"
        ).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(CloudinaryStorageClient.class);
            CloudinaryStorageClient ctxClient = context.getBean(CloudinaryStorageClient.class);
            assertThat(ctxClient).isInstanceOf(RealCloudinaryStorageClient.class);
            assertThat(ctxClient.isEnabled()).isTrue();
        });
    }

    // --- Scenario 3: enabled=true and ANY required credential is missing or blank ---

    @Test
    @DisplayName("Scenario 3: enabled=true and missing all credentials fails application startup with IllegalStateException")
    void scenario3_enabledMissingAllCredentialsFailsStartup() {
        CloudinaryProperties props = new CloudinaryProperties();
        props.setEnabled(true);

        CloudinaryConfig config = new CloudinaryConfig(props);
        assertThatThrownBy(config::cloudinaryStorageClient)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Cloudinary is enabled but cloud-name, api-key, or api-secret is missing or blank");

        contextRunner.withPropertyValues("cineswift.poster.cloudinary.enabled=true")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .hasRootCauseInstanceOf(IllegalStateException.class)
                            .hasRootCauseMessage("Cloudinary is enabled but cloud-name, api-key, or api-secret is missing or blank");
                });
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t\n"})
    @DisplayName("Scenario 3: enabled=true with missing or blank cloud-name fails startup")
    void scenario3_invalidCloudName(String cloudName) {
        CloudinaryProperties props = new CloudinaryProperties();
        props.setEnabled(true);
        props.setCloudName(cloudName);
        props.setApiKey("valid-key");
        props.setApiSecret("valid-secret");

        CloudinaryConfig config = new CloudinaryConfig(props);
        assertThatThrownBy(config::cloudinaryStorageClient)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Cloudinary is enabled but cloud-name, api-key, or api-secret is missing or blank");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t\n"})
    @DisplayName("Scenario 3: enabled=true with missing or blank api-key fails startup")
    void scenario3_invalidApiKey(String apiKey) {
        CloudinaryProperties props = new CloudinaryProperties();
        props.setEnabled(true);
        props.setCloudName("valid-cloud");
        props.setApiKey(apiKey);
        props.setApiSecret("valid-secret");

        CloudinaryConfig config = new CloudinaryConfig(props);
        assertThatThrownBy(config::cloudinaryStorageClient)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Cloudinary is enabled but cloud-name, api-key, or api-secret is missing or blank");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t\n"})
    @DisplayName("Scenario 3: enabled=true with missing or blank api-secret fails startup")
    void scenario3_invalidApiSecret(String apiSecret) {
        CloudinaryProperties props = new CloudinaryProperties();
        props.setEnabled(true);
        props.setCloudName("valid-cloud");
        props.setApiKey("valid-key");
        props.setApiSecret(apiSecret);

        CloudinaryConfig config = new CloudinaryConfig(props);
        assertThatThrownBy(config::cloudinaryStorageClient)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Cloudinary is enabled but cloud-name, api-key, or api-secret is missing or blank");
    }

    @Test
    @DisplayName("Scenario 3: enabled=true and blank individual credentials in Spring context fails startup")
    void scenario3_blankCredentialsInSpringContextFailsStartup() {
        contextRunner.withPropertyValues(
                "cineswift.poster.cloudinary.enabled=true",
                "cineswift.poster.cloudinary.cloud-name=   ",
                "cineswift.poster.cloudinary.api-key=valid-key",
                "cineswift.poster.cloudinary.api-secret=valid-secret"
        ).run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure())
                    .hasRootCauseInstanceOf(IllegalStateException.class);
        });

        contextRunner.withPropertyValues(
                "cineswift.poster.cloudinary.enabled=true",
                "cineswift.poster.cloudinary.cloud-name=valid-cloud",
                "cineswift.poster.cloudinary.api-key=   ",
                "cineswift.poster.cloudinary.api-secret=valid-secret"
        ).run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure())
                    .hasRootCauseInstanceOf(IllegalStateException.class);
        });

        contextRunner.withPropertyValues(
                "cineswift.poster.cloudinary.enabled=true",
                "cineswift.poster.cloudinary.cloud-name=valid-cloud",
                "cineswift.poster.cloudinary.api-key=valid-key",
                "cineswift.poster.cloudinary.api-secret=   "
        ).run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure())
                    .hasRootCauseInstanceOf(IllegalStateException.class);
        });
    }

    @Test
    @DisplayName("Disabled Cloudinary Guard: POST /api/movies/{id}/posters returns 503")
    void uploadPosterReturns503WhenDisabled() throws Exception {
        Movie movie = createAndRegisterMovie(UUID.randomUUID().toString().substring(0, 6));
        MockMultipartFile file = new MockMultipartFile("file", "test.jpg", "image/jpeg", createTestJpeg());

        mockMvc.perform(multipart("/api/movies/{id}/posters", movie.getMovieId())
                        .file(file)
                        .with(adminAuth()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"))
                .andExpect(jsonPath("$.message").value("Cloudinary poster storage integration is disabled"));
    }

    @Test
    @DisplayName("Disabled Cloudinary Guard: PUT /api/movies/{id}/posters/{posterId} returns 503")
    void replacePosterReturns503WhenDisabled() throws Exception {
        Movie movie = createAndRegisterMovie(UUID.randomUUID().toString().substring(0, 6));
        MoviePoster poster = MoviePoster.builder()
                .movie(movie)
                .posterUrl("https://res.cloudinary.com/demo/image/upload/sample.jpg")
                .cloudinaryPublicId("sample_id")
                .build();
        movie.addPoster(poster);
        moviePosterRepository.save(poster);

        MockMultipartFile file = new MockMultipartFile("file", "test.jpg", "image/jpeg", createTestJpeg());

        MockMultipartHttpServletRequestBuilder builder = MockMvcRequestBuilders.multipart(
                "/api/movies/{id}/posters/{posterId}", movie.getMovieId(), poster.getPosterId());
        builder.with(request -> {
            request.setMethod("PUT");
            return request;
        });

        mockMvc.perform(builder
                        .file(file)
                        .with(adminAuth()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"))
                .andExpect(jsonPath("$.message").value("Cloudinary poster storage integration is disabled"));
    }

    @Test
    @DisplayName("Disabled Cloudinary Guard: DELETE Cloudinary poster returns 503 before DB deletion; DELETE external poster succeeds with 204")
    void deletePosterGuardMatrix() throws Exception {
        Movie movie = createAndRegisterMovie(UUID.randomUUID().toString().substring(0, 6));

        MoviePoster cloudinaryPoster = MoviePoster.builder()
                .movie(movie)
                .posterUrl("https://res.cloudinary.com/demo/image/upload/sample.jpg")
                .cloudinaryPublicId("sample_public_id")
                .build();
        moviePosterRepository.save(cloudinaryPoster);

        MoviePoster externalPoster = MoviePoster.builder()
                .movie(movie)
                .posterUrl("https://cdn.external.com/poster.jpg")
                .build();
        moviePosterRepository.save(externalPoster);

        // 1. Delete Cloudinary poster -> returns 503 and record remains in DB
        mockMvc.perform(delete("/api/movies/{id}/posters/{posterId}", movie.getMovieId(), cloudinaryPoster.getPosterId())
                        .with(adminAuth()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));

        assertThat(moviePosterRepository.existsById(cloudinaryPoster.getPosterId())).isTrue();

        // 2. Delete external poster -> succeeds with 204
        mockMvc.perform(delete("/api/movies/{id}/posters/{posterId}", movie.getMovieId(), externalPoster.getPosterId())
                        .with(adminAuth()))
                .andExpect(status().isNoContent());

        assertThat(moviePosterRepository.existsById(externalPoster.getPosterId())).isFalse();
    }

    @Test
    @DisplayName("Disabled Cloudinary Guard: Legacy updateMovie removing Cloudinary poster returns 503; removing external poster succeeds with 200")
    void legacyUpdateMoviePosterGuardMatrix() throws Exception {
        Movie movie = createAndRegisterMovie(UUID.randomUUID().toString().substring(0, 6));

        MoviePoster cloudinaryPoster = MoviePoster.builder()
                .movie(movie)
                .posterUrl("https://res.cloudinary.com/demo/image/upload/sample.jpg")
                .cloudinaryPublicId("sample_public_id")
                .build();
        moviePosterRepository.save(cloudinaryPoster);

        MoviePoster externalPoster = MoviePoster.builder()
                .movie(movie)
                .posterUrl("https://cdn.external.com/poster.jpg")
                .build();
        moviePosterRepository.save(externalPoster);

        // 1. Update removing Cloudinary poster -> returns 503 and DB unchanged
        String updateRemovingCloudinary = """
            {
                "posterUrls": ["https://cdn.external.com/poster.jpg"]
            }
        """;
        mockMvc.perform(put("/api/movies/{id}", movie.getMovieId())
                        .with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateRemovingCloudinary))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));

        assertThat(moviePosterRepository.existsById(cloudinaryPoster.getPosterId())).isTrue();

        // 2. Update retaining Cloudinary poster but removing external poster -> succeeds with 200
        String updateRetainingCloudinary = """
            {
                "posterUrls": ["https://res.cloudinary.com/demo/image/upload/sample.jpg", "https://cdn.external.com/new_poster.jpg"]
            }
        """;
        mockMvc.perform(put("/api/movies/{id}", movie.getMovieId())
                        .with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateRetainingCloudinary))
                .andExpect(status().isOk());

        assertThat(moviePosterRepository.existsById(cloudinaryPoster.getPosterId())).isTrue();
        assertThat(moviePosterRepository.existsById(externalPoster.getPosterId())).isFalse();
    }

    @Test
    @DisplayName("Disabled Cloudinary Guard: deleteMovie with Cloudinary poster returns 503; with external poster succeeds with 204")
    void deleteMovieGuardMatrix() throws Exception {
        Movie movieCloud = createAndRegisterMovie("Cloud_" + UUID.randomUUID().toString().substring(0, 6));
        MoviePoster cloudPoster = MoviePoster.builder()
                .movie(movieCloud)
                .posterUrl("https://res.cloudinary.com/demo/image/upload/sample.jpg")
                .cloudinaryPublicId("sample_public_id")
                .build();
        moviePosterRepository.save(cloudPoster);

        // 1. Delete movie containing Cloudinary poster -> returns 503 and movie is preserved
        mockMvc.perform(delete("/api/movies/{id}", movieCloud.getMovieId())
                        .with(adminAuth()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));

        assertThat(movieRepository.existsById(movieCloud.getMovieId())).isTrue();

        // 2. Delete movie containing only external posters -> succeeds with 204
        Movie movieExt = createAndRegisterMovie("Ext_" + UUID.randomUUID().toString().substring(0, 6));
        MoviePoster extPoster = MoviePoster.builder()
                .movie(movieExt)
                .posterUrl("https://cdn.external.com/poster.jpg")
                .build();
        moviePosterRepository.save(extPoster);

        mockMvc.perform(delete("/api/movies/{id}", movieExt.getMovieId())
                        .with(adminAuth()))
                .andExpect(status().isNoContent());

        assertThat(movieRepository.existsById(movieExt.getMovieId())).isFalse();
    }

    @Test
    @DisplayName("Disabled Cloudinary Guard: GET /posters and public movie reads continue working normally")
    void readOperationsWorkWhenCloudinaryDisabled() throws Exception {
        Movie movie = createAndRegisterMovie(UUID.randomUUID().toString().substring(0, 6));
        MoviePoster poster = MoviePoster.builder()
                .movie(movie)
                .posterUrl("https://cdn.external.com/poster.jpg")
                .build();
        moviePosterRepository.save(poster);

        // 1. Admin GET /posters -> 200 OK
        mockMvc.perform(get("/api/movies/{id}/posters", movie.getMovieId())
                        .with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].posterUrl").value("https://cdn.external.com/poster.jpg"))
                .andExpect(jsonPath("$[0].storageProvider").value("EXTERNAL"));

        // 2. Public GET /api/movies/{id} -> 200 OK
        mockMvc.perform(get("/api/movies/{id}", movie.getMovieId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.movieId").value(movie.getMovieId()))
                .andExpect(jsonPath("$.posterUrls[0]").value("https://cdn.external.com/poster.jpg"));
    }
}
