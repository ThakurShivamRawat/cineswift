package com.cineswift.common.observability;

import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
import com.cineswift.user.internal.model.User;
import com.cineswift.user.internal.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.Status;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ActuatorHealthSecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private com.cineswift.test.util.TestFixtureRegistry registry;

    private String adminToken;
    private String customerToken;
    private String hostToken;

    @org.junit.jupiter.api.AfterEach
    void tearDown() {
        customerToken = null;
        hostToken = null;
        registry.cleanUp();
    }

    @BeforeEach
    void setUpTokens() throws Exception {
        if (adminToken == null) {
            String adminLoginPayload = """
                    {
                        "email": "admin@cineswift.com",
                        "password": "AdminSecret123!"
                    }
                    """;
            MvcResult adminResult = mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(adminLoginPayload))
                    .andExpect(status().isOk())
                    .andReturn();
            adminToken = adminResult.getResponse().getContentAsString()
                    .split("\"accessToken\":\"")[1].split("\"")[0];
        }

        if (customerToken == null) {
            String suffix = UUID.randomUUID().toString().substring(0, 8);
            String customerEmail = "cust_actuator_" + suffix + "@cineswift.com";
            User savedCustomer = userRepository.save(User.builder()
                    .userFullName("Actuator Customer")
                    .userDob(LocalDate.of(1995, 5, 20))
                    .userEmail(customerEmail)
                    .passwordHash(passwordEncoder.encode("Password123!"))
                    .userRole(UserRole.CUSTOMER)
                    .userAccountStatus(UserAccountStatus.ACTIVE)
                    .build());
            registry.registerUser(savedCustomer.getUserId());

            String customerLoginPayload = String.format("""
                    {
                        "email": "%s",
                        "password": "Password123!"
                    }
                    """, customerEmail);
            MvcResult customerResult = mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(customerLoginPayload))
                    .andExpect(status().isOk())
                    .andReturn();
            customerToken = customerResult.getResponse().getContentAsString()
                    .split("\"accessToken\":\"")[1].split("\"")[0];
        }

        if (hostToken == null) {
            String suffix = UUID.randomUUID().toString().substring(0, 8);
            String hostEmail = "host_actuator_" + suffix + "@cineswift.com";
            User savedHost = userRepository.save(User.builder()
                    .userFullName("Actuator Host")
                    .userDob(LocalDate.of(1990, 1, 1))
                    .userEmail(hostEmail)
                    .passwordHash(passwordEncoder.encode("Password123!"))
                    .userRole(UserRole.HOST)
                    .userAccountStatus(UserAccountStatus.ACTIVE)
                    .build());
            registry.registerUser(savedHost.getUserId());

            String hostLoginPayload = String.format("""
                    {
                        "email": "%s",
                        "password": "Password123!"
                    }
                    """, hostEmail);
            MvcResult hostResult = mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(hostLoginPayload))
                    .andExpect(status().isOk())
                    .andReturn();
            hostToken = hostResult.getResponse().getContentAsString()
                    .split("\"accessToken\":\"")[1].split("\"")[0];
        }
    }

    @Test
    @DisplayName("Anonymous GET /actuator/health returns 200 with aggregate status only (no component details)")
    void anonymousHealthReturnsAggregateStatusOnly() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist())
                .andExpect(jsonPath("$.details").doesNotExist());
    }

    @Test
    @DisplayName("Anonymous GET /actuator/health/liveness returns 200 UP")
    void anonymousLivenessReturnsUp() throws Exception {
        mockMvc.perform(get("/actuator/health/liveness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    @DisplayName("Anonymous GET /actuator/health/readiness returns 200 UP")
    void anonymousReadinessReturnsUp() throws Exception {
        mockMvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    @DisplayName("ADMIN GET /actuator/health returns 200 and exposes component health details")
    void adminHealthExposesComponentDetails() throws Exception {
        mockMvc.perform(get("/actuator/health")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").exists())
                .andExpect(jsonPath("$.components.db").exists());
    }

    @Test
    @DisplayName("CUSTOMER GET /actuator/health returns 200 but does NOT expose component details")
    void customerHealthDoesNotExposeComponentDetails() throws Exception {
        mockMvc.perform(get("/actuator/health")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist());
    }

    @Test
    @DisplayName("Unauthenticated GET /actuator/metrics returns 401 Unauthorized")
    void unauthenticatedMetricsReturns401() throws Exception {
        mockMvc.perform(get("/actuator/metrics"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("CUSTOMER GET /actuator/metrics returns 403 Forbidden")
    void customerMetricsReturns403() throws Exception {
        mockMvc.perform(get("/actuator/metrics")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("HOST GET /actuator/metrics returns 403 Forbidden")
    void hostMetricsReturns403() throws Exception {
        mockMvc.perform(get("/actuator/metrics")
                        .header("Authorization", "Bearer " + hostToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("ADMIN GET /actuator/metrics returns 200 and list of metric names")
    void adminMetricsReturns200() throws Exception {
        mockMvc.perform(get("/actuator/metrics")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.names").isArray());
    }

    @Test
    @DisplayName("Security: Metric names and tags do not leak sensitive credentials, tokens or secrets")
    void metricsDoNotExposeSensitiveData() throws Exception {
        MvcResult result = mockMvc.perform(get("/actuator/metrics")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();

        String body = result.getResponse().getContentAsString().toLowerCase();
        assertThat(body).doesNotContain("password");
        assertThat(body).doesNotContain("secret");
        assertThat(body).doesNotContain("credential");
        assertThat(body).doesNotContain("apikey");
        assertThat(body).doesNotContain("auth_version");
    }

    @Test
    @DisplayName("Sensitive endpoints (/actuator/env, /actuator/beans) are not exposed and return 404")
    void sensitiveEndpointsDisabled() throws Exception {
        mockMvc.perform(get("/actuator/env")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/actuator/beans")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Unit test: CineSwiftRedisHealthIndicator returns UP with DEGRADED_POSTGRES_FALLBACK on Redis failure")
    @SuppressWarnings("unchecked")
    void redisHealthIndicatorDegradedMode() {
        StringRedisTemplate mockRedisTemplate = mock(StringRedisTemplate.class);
        when(mockRedisTemplate.execute(any(RedisCallback.class)))
                .thenThrow(new RedisConnectionFailureException("Simulated Redis outage"));

        CineSwiftRedisHealthIndicator indicator = new CineSwiftRedisHealthIndicator(mockRedisTemplate);
        Health health = indicator.health();

        assertThat(health.getStatus()).isEqualTo(Status.UP);
        assertThat(health.getDetails()).containsEntry("mode", "DEGRADED_POSTGRES_FALLBACK");
        assertThat(health.getDetails()).containsEntry("fallback", "PostgreSQL authoritative row locks active");
        assertThat(health.getDetails()).containsKey("error");
    }

    @Test
    @DisplayName("Unit test: CineSwiftRedisHealthIndicator returns UP with ONLINE on Redis healthy")
    @SuppressWarnings("unchecked")
    void redisHealthIndicatorHealthyMode() {
        StringRedisTemplate mockRedisTemplate = mock(StringRedisTemplate.class);
        when(mockRedisTemplate.execute(any(RedisCallback.class))).thenReturn("PONG");

        CineSwiftRedisHealthIndicator indicator = new CineSwiftRedisHealthIndicator(mockRedisTemplate);
        Health health = indicator.health();

        assertThat(health.getStatus()).isEqualTo(Status.UP);
        assertThat(health.getDetails()).containsEntry("mode", "ONLINE");
        assertThat(health.getDetails()).containsKey("latencyMs");
    }
}
