package com.cineswift.movie;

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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class MovieIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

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

    private RequestPostProcessor customerAuth() {
        return jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                .jwt(j -> j.subject("2").claim("role", "CUSTOMER"));
    }

    private Long extractId(String response, String field) {
        Matcher m = Pattern.compile("\"" + field + "\"\\s*:\\s*(\\d+)").matcher(response);
        if (m.find()) {
            return Long.parseLong(m.group(1));
        }
        throw new IllegalStateException("Field " + field + " not found in: " + response);
    }

    @Test
    @DisplayName("Complete Movie Catalog lifecycle via REST APIs")
    void movieCatalogLifecycle() throws Exception {
        String uniqueSuffix = UUID.randomUUID().toString().substring(0, 6);

        // 1. Create Genre as ADMIN
        MvcResult genreRes = mockMvc.perform(post("/api/genres")
                        .with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"genreName\":\"Sci-Fi %s\"}", uniqueSuffix)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.genreId").isNumber())
                .andReturn();
        Long genreId = extractId(genreRes.getResponse().getContentAsString(), "genreId");
        registry.registerGenre(genreId);

        // 2. Create Language as ADMIN
        MvcResult langRes = mockMvc.perform(post("/api/languages")
                        .with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"languageName\":\"Language %s\"}", uniqueSuffix)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.languageId").isNumber())
                .andReturn();
        Long languageId = extractId(langRes.getResponse().getContentAsString(), "languageId");
        registry.registerLanguage(languageId);

        // 3. Create Certificate as ADMIN
        MvcResult certRes = mockMvc.perform(post("/api/certificates")
                        .with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"certificateSymbol\":\"C%s\"}", uniqueSuffix)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.certificateId").isNumber())
                .andReturn();
        Long certificateId = extractId(certRes.getResponse().getContentAsString(), "certificateId");
        registry.registerCertificate(certificateId);

        // 4. Create Projection as ADMIN
        MvcResult projRes = mockMvc.perform(post("/api/projections")
                        .with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"projectionName\":\"IMAX %s\"}", uniqueSuffix)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.projectionId").isNumber())
                .andReturn();
        Long projectionId = extractId(projRes.getResponse().getContentAsString(), "projectionId");
        registry.registerProjection(projectionId);

        // 5. Create Movie as ADMIN
        String moviePayload = String.format("""
                {
                    "movieTitle": "Interstellar %s",
                    "movieDescription": "Space travel",
                    "genreIds": [%d]
                }
                """, uniqueSuffix, genreId);

        MvcResult movieRes = mockMvc.perform(post("/api/movies")
                        .with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(moviePayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.movieId").isNumber())
                .andReturn();
        Long movieId = extractId(movieRes.getResponse().getContentAsString(), "movieId");
        registry.registerMovie(movieId);

        // 6. Associate Projection with Movie as ADMIN
        mockMvc.perform(post("/api/movies/" + movieId + "/projections")
                        .with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"projectionId\":%d}", projectionId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.projectionId").value(projectionId));
        registry.registerMovieProjection(movieId, projectionId);

        // 7. Create Movie Release as ADMIN
        String releasePayload = String.format("""
                {
                    "languageId": %d,
                    "certificateId": %d,
                    "movieDuration": 169,
                    "releaseDate": "2026-11-07"
                }
                """, languageId, certificateId);

        mockMvc.perform(post("/api/movies/" + movieId + "/releases")
                        .with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(releasePayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.movieReleaseId").value(1))
                .andExpect(jsonPath("$.movieDuration").value(169));
        registry.registerMovieRelease(movieId, 1L);

        // 8. Query Movie as CUSTOMER
        mockMvc.perform(get("/api/movies/" + movieId)
                        .with(customerAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.movieId").value(movieId));
    }

    @Test
    @DisplayName("Customer attempting to create movie receives 403 Forbidden")
    void customerCannotCreateMovie() throws Exception {
        String payload = """
                {
                    "movieTitle": "Unauthorized Movie"
                }
                """;

        mockMvc.perform(post("/api/movies")
                        .with(customerAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isForbidden());
    }
}
