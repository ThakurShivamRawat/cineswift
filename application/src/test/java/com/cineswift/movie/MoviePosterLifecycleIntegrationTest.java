package com.cineswift.movie;

import com.cineswift.common.exception.UpstreamServiceException;
import com.cineswift.movie.api.model.MovieStatus;
import com.cineswift.movie.internal.cloudinary.CloudinaryStorageClient;
import com.cineswift.movie.internal.cloudinary.CloudinaryUploadResult;
import com.cineswift.movie.internal.model.Movie;
import com.cineswift.movie.internal.model.MoviePoster;
import com.cineswift.movie.internal.repository.MoviePosterRepository;
import com.cineswift.movie.internal.repository.MovieRepository;
import com.cineswift.movie.internal.service.MoviePosterPersistenceService;
import com.cineswift.test.util.TestFixtureRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class MoviePosterLifecycleIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CloudinaryStorageClient cloudinaryStorageClient;

    @MockitoSpyBean
    private MoviePosterPersistenceService moviePosterPersistenceService;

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

    private byte[] createTestJpeg(int width, int height) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(image, "jpg", baos);
        return baos.toByteArray();
    }

    private Movie createAndRegisterMovie(String titleSuffix) {
        Movie movie = Movie.builder()
                .movieTitle("Lifecycle Movie " + titleSuffix)
                .movieDescription("Testing movie poster lifecycle")
                .movieStatus(MovieStatus.ACTIVE)
                .build();
        Movie saved = movieRepository.save(movie);
        registry.registerMovie(saved.getMovieId());
        return saved;
    }

    @Test
    @DisplayName("Replace poster: Uploads new asset before old is deleted; deletes old asset after DB commit")
    void replacePosterSucceedsWithStrictOrdering() throws Exception {
        Movie movie = createAndRegisterMovie(UUID.randomUUID().toString().substring(0, 6));

        MoviePoster initialPoster = MoviePoster.builder()
                .movie(movie)
                .posterUrl("https://res.cloudinary.com/test/image/upload/old_public_id")
                .cloudinaryPublicId("old_public_id")
                .cloudinaryAssetId("old_asset_id")
                .format("JPEG")
                .width(300)
                .height(400)
                .bytes(10000L)
                .build();
        moviePosterRepository.save(initialPoster);

        MockMultipartFile file = new MockMultipartFile("file", "replacement.png", "image/png", createTestJpeg(500, 700));

        when(cloudinaryStorageClient.uploadImage(any(), any(), any())).thenAnswer(invocation -> {
            String newPublicId = invocation.getArgument(2);
            return new CloudinaryUploadResult(
                    newPublicId,
                    "new_asset_999",
                    "https://res.cloudinary.com/test/image/upload/" + newPublicId,
                    "https://res.cloudinary.com/test/image/upload/f_auto,q_auto,w_600,c_limit/" + newPublicId,
                    "JPEG",
                    500,
                    700,
                    18000L
            );
        });

        MockMultipartHttpServletRequestBuilder builder = MockMvcRequestBuilders.multipart(
                "/api/movies/{id}/posters/{posterId}", movie.getMovieId(), initialPoster.getPosterId());
        builder.with(request -> {
            request.setMethod("PUT");
            return request;
        });

        mockMvc.perform(builder.file(file).with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.posterId").value(initialPoster.getPosterId()))
                .andExpect(jsonPath("$.format").value("JPEG"))
                .andExpect(jsonPath("$.width").value(500))
                .andExpect(jsonPath("$.height").value(700))
                .andExpect(jsonPath("$.storageProvider").value("CLOUDINARY"));

        // Verify order: 1. uploadImage, 2. replacePosterRecord (DB), 3. deleteImage("old_public_id")
        InOrder inOrder = inOrder(cloudinaryStorageClient, moviePosterPersistenceService);
        inOrder.verify(cloudinaryStorageClient).uploadImage(any(), any(), any());
        inOrder.verify(moviePosterPersistenceService).replacePosterRecord(eq(movie.getMovieId()), eq(initialPoster.getPosterId()), any(), any());
        inOrder.verify(cloudinaryStorageClient).deleteImage(eq("old_public_id"));

        // Verify database state updated
        MoviePoster updatedPoster = moviePosterRepository.findById(initialPoster.getPosterId()).orElseThrow();
        assertThat(updatedPoster.getCloudinaryPublicId()).isNotEqualTo("old_public_id");
        assertThat(updatedPoster.getWidth()).isEqualTo(500);
    }

    @Test
    @DisplayName("Replace poster: Cloudinary upload failure preserves existing poster and returns 502")
    void replacePosterUploadFailurePreservesExistingPoster() throws Exception {
        Movie movie = createAndRegisterMovie(UUID.randomUUID().toString().substring(0, 6));

        MoviePoster initialPoster = MoviePoster.builder()
                .movie(movie)
                .posterUrl("https://res.cloudinary.com/test/image/upload/initial_id")
                .cloudinaryPublicId("initial_id")
                .width(300)
                .height(400)
                .build();
        moviePosterRepository.save(initialPoster);

        MockMultipartFile file = new MockMultipartFile("file", "replacement.jpg", "image/jpeg", createTestJpeg(200, 200));

        when(cloudinaryStorageClient.uploadImage(any(), any(), any()))
                .thenThrow(new UpstreamServiceException("Cloudinary upload timed out"));

        MockMultipartHttpServletRequestBuilder builder = MockMvcRequestBuilders.multipart(
                "/api/movies/{id}/posters/{posterId}", movie.getMovieId(), initialPoster.getPosterId());
        builder.with(request -> {
            request.setMethod("PUT");
            return request;
        });

        mockMvc.perform(builder.file(file).with(adminAuth()))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("BAD_GATEWAY"));

        // Existing poster must remain untouched
        MoviePoster preserved = moviePosterRepository.findById(initialPoster.getPosterId()).orElseThrow();
        assertThat(preserved.getCloudinaryPublicId()).isEqualTo("initial_id");
        verify(cloudinaryStorageClient, never()).deleteImage(any());
    }

    @Test
    @DisplayName("Replace poster: Database update failure triggers compensating deletion of new asset")
    void replacePosterDbFailureTriggersCompensation() throws Exception {
        Movie movie = createAndRegisterMovie(UUID.randomUUID().toString().substring(0, 6));

        MoviePoster initialPoster = MoviePoster.builder()
                .movie(movie)
                .posterUrl("https://res.cloudinary.com/test/image/upload/initial_id")
                .cloudinaryPublicId("initial_id")
                .build();
        moviePosterRepository.save(initialPoster);

        MockMultipartFile file = new MockMultipartFile("file", "replacement.jpg", "image/jpeg", createTestJpeg(200, 200));

        String newPublicId = "movies/" + movie.getMovieId() + "/posters/compensate_me";
        when(cloudinaryStorageClient.uploadImage(any(), any(), any())).thenReturn(
                new CloudinaryUploadResult(
                        newPublicId,
                        "asset_new",
                        "https://res.cloudinary.com/test/image/upload/" + newPublicId,
                        "https://res.cloudinary.com/test/image/upload/f_auto,q_auto,w_600,c_limit/" + newPublicId,
                        "JPEG",
                        200,
                        200,
                        5000L
                )
        );

        // Force database persistence failure
        doThrow(new RuntimeException("Simulated database failure during replace"))
                .when(moviePosterPersistenceService).replacePosterRecord(any(), any(), any(), any());

        MockMultipartHttpServletRequestBuilder builder = MockMvcRequestBuilders.multipart(
                "/api/movies/{id}/posters/{posterId}", movie.getMovieId(), initialPoster.getPosterId());
        builder.with(request -> {
            request.setMethod("PUT");
            return request;
        });

        mockMvc.perform(builder.file(file).with(adminAuth()))
                .andExpect(status().isInternalServerError());

        // Verify compensating deletion was called on newly uploaded asset
        verify(cloudinaryStorageClient).deleteImage(eq(newPublicId));
        // Verify old asset was NOT deleted
        verify(cloudinaryStorageClient, never()).deleteImage(eq("initial_id"));
    }

    @Test
    @DisplayName("Replace poster: Wrong movie returns 404 Not Found")
    void replacePosterWrongMovieReturns404() throws Exception {
        Movie movie1 = createAndRegisterMovie("M1_" + UUID.randomUUID().toString().substring(0, 6));
        Movie movie2 = createAndRegisterMovie("M2_" + UUID.randomUUID().toString().substring(0, 6));

        MoviePoster posterOnMovie1 = MoviePoster.builder()
                .movie(movie1)
                .posterUrl("https://cdn.external.com/poster.jpg")
                .build();
        moviePosterRepository.save(posterOnMovie1);

        MockMultipartFile file = new MockMultipartFile("file", "replacement.jpg", "image/jpeg", createTestJpeg(100, 100));

        MockMultipartHttpServletRequestBuilder builder = MockMvcRequestBuilders.multipart(
                "/api/movies/{id}/posters/{posterId}", movie2.getMovieId(), posterOnMovie1.getPosterId());
        builder.with(request -> {
            request.setMethod("PUT");
            return request;
        });

        mockMvc.perform(builder.file(file).with(adminAuth()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    @DisplayName("Delete poster: Cloudinary poster deletes from DB and deletes remote asset after commit")
    void deleteCloudinaryPosterDeletesRemoteAssetAfterCommit() throws Exception {
        Movie movie = createAndRegisterMovie(UUID.randomUUID().toString().substring(0, 6));

        MoviePoster cloudPoster = MoviePoster.builder()
                .movie(movie)
                .posterUrl("https://res.cloudinary.com/test/image/upload/delete_target")
                .cloudinaryPublicId("delete_target")
                .build();
        moviePosterRepository.save(cloudPoster);

        mockMvc.perform(delete("/api/movies/{id}/posters/{posterId}", movie.getMovieId(), cloudPoster.getPosterId())
                        .with(adminAuth()))
                .andExpect(status().isNoContent());

        assertThat(moviePosterRepository.existsById(cloudPoster.getPosterId())).isFalse();
        verify(cloudinaryStorageClient).deleteImage(eq("delete_target"));
    }

    @Test
    @DisplayName("Delete poster: External URL poster deletes from DB without calling Cloudinary")
    void deleteExternalPosterDoesNotCallCloudinary() throws Exception {
        Movie movie = createAndRegisterMovie(UUID.randomUUID().toString().substring(0, 6));

        MoviePoster extPoster = MoviePoster.builder()
                .movie(movie)
                .posterUrl("https://cdn.external.com/poster.jpg")
                .build();
        moviePosterRepository.save(extPoster);

        mockMvc.perform(delete("/api/movies/{id}/posters/{posterId}", movie.getMovieId(), extPoster.getPosterId())
                        .with(adminAuth()))
                .andExpect(status().isNoContent());

        assertThat(moviePosterRepository.existsById(extPoster.getPosterId())).isFalse();
        verify(cloudinaryStorageClient, never()).deleteImage(any());
    }

    @Test
    @DisplayName("Delete poster: Wrong movie returns 404 Not Found")
    void deletePosterWrongMovieReturns404() throws Exception {
        Movie movie1 = createAndRegisterMovie("M1_" + UUID.randomUUID().toString().substring(0, 6));
        Movie movie2 = createAndRegisterMovie("M2_" + UUID.randomUUID().toString().substring(0, 6));

        MoviePoster posterOnMovie1 = MoviePoster.builder()
                .movie(movie1)
                .posterUrl("https://cdn.external.com/poster.jpg")
                .build();
        moviePosterRepository.save(posterOnMovie1);

        mockMvc.perform(delete("/api/movies/{id}/posters/{posterId}", movie2.getMovieId(), posterOnMovie1.getPosterId())
                        .with(adminAuth()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

        assertThat(moviePosterRepository.existsById(posterOnMovie1.getPosterId())).isTrue();
    }

    @Test
    @DisplayName("Delete poster: Cloudinary post-commit deletion failure logs warning and preserves 204 No Content")
    void deletePosterCloudinaryFailurePostCommitPreserves204() throws Exception {
        Movie movie = createAndRegisterMovie(UUID.randomUUID().toString().substring(0, 6));

        MoviePoster cloudPoster = MoviePoster.builder()
                .movie(movie)
                .posterUrl("https://res.cloudinary.com/test/image/upload/delete_fail_target")
                .cloudinaryPublicId("delete_fail_target")
                .build();
        moviePosterRepository.save(cloudPoster);

        // Remote deletion throws exception post-commit
        doThrow(new UpstreamServiceException("Cloudinary deletion failed: network error"))
                .when(cloudinaryStorageClient).deleteImage(eq("delete_fail_target"));

        mockMvc.perform(delete("/api/movies/{id}/posters/{posterId}", movie.getMovieId(), cloudPoster.getPosterId())
                        .with(adminAuth()))
                .andExpect(status().isNoContent());

        // DB record was successfully committed and deleted
        assertThat(moviePosterRepository.existsById(cloudPoster.getPosterId())).isFalse();
    }
}
