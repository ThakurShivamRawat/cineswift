package com.cineswift.movie;

import com.cineswift.movie.api.model.MovieStatus;
import com.cineswift.movie.internal.cloudinary.CloudinaryStorageClient;
import com.cineswift.movie.internal.cloudinary.CloudinaryUploadResult;
import com.cineswift.movie.internal.model.Movie;
import com.cineswift.movie.internal.model.MoviePoster;
import com.cineswift.movie.internal.repository.MoviePosterRepository;
import com.cineswift.movie.internal.repository.MovieRepository;
import com.cineswift.test.util.TestFixtureRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class MoviePosterUploadIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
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

    private RequestPostProcessor customerAuth() {
        return jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                .jwt(j -> j.subject("2").claim("role", "CUSTOMER"));
    }

    private RequestPostProcessor hostAuth() {
        return jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_HOST"))
                .jwt(j -> j.subject("3").claim("role", "HOST"));
    }

    private byte[] createTestJpeg(int width, int height) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(image, "jpg", baos);
        return baos.toByteArray();
    }

    private Movie createAndRegisterMovie(String titleSuffix) {
        Movie movie = Movie.builder()
                .movieTitle("Upload Test Movie " + titleSuffix)
                .movieDescription("Testing movie poster upload")
                .movieStatus(MovieStatus.ACTIVE)
                .build();
        Movie saved = movieRepository.save(movie);
        registry.registerMovie(saved.getMovieId());
        return saved;
    }

    @Test
    @DisplayName("Verify strict transaction separation: No active database transaction during Cloudinary upload")
    void verifyNoActiveDbTransactionDuringUpload() throws Exception {
        Movie movie = createAndRegisterMovie(UUID.randomUUID().toString().substring(0, 6));
        MockMultipartFile file = new MockMultipartFile("file", "poster.jpg", "image/jpeg", createTestJpeg(300, 450));

        AtomicBoolean wasTxActiveDuringUpload = new AtomicBoolean(true);

        when(cloudinaryStorageClient.uploadImage(any(), any(), any())).thenAnswer(invocation -> {
            wasTxActiveDuringUpload.set(TransactionSynchronizationManager.isActualTransactionActive());
            String publicId = invocation.getArgument(2);
            return new CloudinaryUploadResult(
                    publicId,
                    "asset_123",
                    "https://res.cloudinary.com/test/image/upload/" + publicId,
                    "https://res.cloudinary.com/test/image/upload/f_auto,q_auto,w_600,c_limit/" + publicId,
                    "JPEG",
                    300,
                    450,
                    12345L
            );
        });

        mockMvc.perform(multipart("/api/movies/{id}/posters", movie.getMovieId())
                        .file(file)
                        .with(adminAuth()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.posterId").isNumber())
                .andExpect(jsonPath("$.storageProvider").value("CLOUDINARY"));

        assertThat(wasTxActiveDuringUpload.get())
                .withFailMessage("A database transaction was active during Cloudinary upload! Strict transaction separation violated.")
                .isFalse();
    }

    @Test
    @DisplayName("ADMIN upload succeeds (201 Created), returns metadata and public GET does not leak Cloudinary IDs")
    void uploadPosterSucceedsAndPublicReadDoesNotLeakInternalIds() throws Exception {
        Movie movie = createAndRegisterMovie(UUID.randomUUID().toString().substring(0, 6));
        MockMultipartFile file = new MockMultipartFile("file", "poster.jpg", "image/jpeg", createTestJpeg(400, 600));

        when(cloudinaryStorageClient.uploadImage(any(), any(), any())).thenAnswer(invocation -> {
            String publicId = invocation.getArgument(2);
            return new CloudinaryUploadResult(
                    publicId,
                    "asset_abc999",
                    "https://res.cloudinary.com/test/image/upload/" + publicId,
                    "https://res.cloudinary.com/test/image/upload/f_auto,q_auto,w_600,c_limit/" + publicId,
                    "JPEG",
                    400,
                    600,
                    25000L
            );
        });

        MvcResult uploadRes = mockMvc.perform(multipart("/api/movies/{id}/posters", movie.getMovieId())
                        .file(file)
                        .with(adminAuth()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.posterId").isNumber())
                .andExpect(jsonPath("$.posterUrl").value(org.hamcrest.Matchers.containsString("f_auto,q_auto,w_600,c_limit")))
                .andExpect(jsonPath("$.format").value("JPEG"))
                .andExpect(jsonPath("$.width").value(400))
                .andExpect(jsonPath("$.height").value(600))
                .andExpect(jsonPath("$.bytes").value((int) file.getSize()))
                .andExpect(jsonPath("$.storageProvider").value("CLOUDINARY"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andReturn();

        // Verify DB row exists with metadata and Cloudinary IDs
        List<MoviePoster> dbPosters = moviePosterRepository.findByMovieMovieIdOrderByPosterIdAsc(movie.getMovieId());
        assertThat(dbPosters).hasSize(1);
        MoviePoster dbPoster = dbPosters.getFirst();
        assertThat(dbPoster.getCloudinaryPublicId()).isNotEmpty();
        assertThat(dbPoster.getCloudinaryAssetId()).isEqualTo("asset_abc999");

        // Verify public movie GET does NOT leak internal Cloudinary publicId or assetId
        mockMvc.perform(get("/api/movies/{id}", movie.getMovieId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.posterUrls[0]").value(dbPoster.getPosterUrl()))
                .andExpect(jsonPath("$.cloudinaryPublicId").doesNotExist())
                .andExpect(jsonPath("$.cloudinaryAssetId").doesNotExist())
                .andExpect(jsonPath("$.publicId").doesNotExist());
    }

    @Test
    @DisplayName("Upload multiple posters for the same movie")
    void uploadMultiplePostersForSameMovie() throws Exception {
        Movie movie = createAndRegisterMovie(UUID.randomUUID().toString().substring(0, 6));

        when(cloudinaryStorageClient.uploadImage(any(), any(), any())).thenAnswer(invocation -> {
            String publicId = invocation.getArgument(2);
            return new CloudinaryUploadResult(
                    publicId,
                    "asset_" + UUID.randomUUID(),
                    "https://res.cloudinary.com/test/image/upload/" + publicId,
                    "https://res.cloudinary.com/test/image/upload/f_auto,q_auto,w_600,c_limit/" + publicId,
                    "JPEG",
                    200,
                    300,
                    15000L
            );
        });

        MockMultipartFile file1 = new MockMultipartFile("file", "poster1.jpg", "image/jpeg", createTestJpeg(200, 300));
        MockMultipartFile file2 = new MockMultipartFile("file", "poster2.jpg", "image/jpeg", createTestJpeg(200, 300));

        mockMvc.perform(multipart("/api/movies/{id}/posters", movie.getMovieId())
                        .file(file1)
                        .with(adminAuth()))
                .andExpect(status().isCreated());

        mockMvc.perform(multipart("/api/movies/{id}/posters", movie.getMovieId())
                        .file(file2)
                        .with(adminAuth()))
                .andExpect(status().isCreated());

        List<MoviePoster> dbPosters = moviePosterRepository.findByMovieMovieIdOrderByPosterIdAsc(movie.getMovieId());
        assertThat(dbPosters).hasSize(2);
    }

    @Test
    @DisplayName("Upload to non-existent movie returns 404 Not Found")
    void uploadToNonExistentMovieReturns404() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "poster.jpg", "image/jpeg", createTestJpeg(200, 300));

        mockMvc.perform(multipart("/api/movies/{id}/posters", 999999L)
                        .file(file)
                        .with(adminAuth()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    @DisplayName("Security Matrix: Verify 401 Unauthorized for all poster endpoints without authentication")
    void securityMatrixUnauthenticated() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "poster.jpg", "image/jpeg", createTestJpeg(100, 100));

        // POST
        mockMvc.perform(multipart("/api/movies/1/posters").file(file))
                .andExpect(status().isUnauthorized());

        // PUT
        MockMultipartHttpServletRequestBuilder putBuilder = MockMvcRequestBuilders.multipart("/api/movies/1/posters/1");
        putBuilder.with(request -> {
            request.setMethod("PUT");
            return request;
        });
        mockMvc.perform(putBuilder.file(file))
                .andExpect(status().isUnauthorized());

        // DELETE
        mockMvc.perform(delete("/api/movies/1/posters/1"))
                .andExpect(status().isUnauthorized());

        // GET
        mockMvc.perform(get("/api/movies/1/posters"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Security Matrix: Verify 403 Forbidden for CUSTOMER and HOST roles on poster endpoints")
    void securityMatrixForbiddenRoles() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "poster.jpg", "image/jpeg", createTestJpeg(100, 100));

        List<RequestPostProcessor> nonAdminAuths = List.of(customerAuth(), hostAuth());

        for (RequestPostProcessor auth : nonAdminAuths) {
            // POST
            mockMvc.perform(multipart("/api/movies/1/posters").file(file).with(auth))
                    .andExpect(status().isForbidden());

            // PUT
            MockMultipartHttpServletRequestBuilder putBuilder = MockMvcRequestBuilders.multipart("/api/movies/1/posters/1");
            putBuilder.with(request -> {
                request.setMethod("PUT");
                return request;
            });
            mockMvc.perform(putBuilder.file(file).with(auth))
                    .andExpect(status().isForbidden());

            // DELETE
            mockMvc.perform(delete("/api/movies/1/posters/1").with(auth))
                    .andExpect(status().isForbidden());

            // GET
            mockMvc.perform(get("/api/movies/1/posters").with(auth))
                    .andExpect(status().isForbidden());
        }
    }
}
