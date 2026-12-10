package com.cineswift.booking;

import com.cineswift.booking.api.service.ReservationSettingsService;
import com.cineswift.booking.internal.entity.ReservationSettings;
import com.cineswift.booking.internal.repository.ReservationSettingsRepository;
import com.cineswift.test.util.TestFixtureRegistry;
import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
import com.cineswift.user.internal.model.User;
import com.cineswift.user.internal.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ReservationSettingsControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ReservationSettingsRepository reservationSettingsRepository;

    @Autowired
    private ReservationSettingsService reservationSettingsService;

    @Autowired
    private TestFixtureRegistry registry;

    private String adminToken;
    private String customerToken;
    private String hostToken;

    @BeforeEach
    void setUp() throws Exception {
        if (adminToken == null) {
            String adminLogin = """
                    {
                        "email": "admin@cineswift.com",
                        "password": "AdminSecret123!"
                    }
                    """;
            MvcResult res = mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(adminLogin))
                    .andExpect(status().isOk())
                    .andReturn();
            adminToken = res.getResponse().getContentAsString().split("\"accessToken\":\"")[1].split("\"")[0];
        }

        if (customerToken == null) {
            String suffix = UUID.randomUUID().toString().substring(0, 8);
            String email = "cust_settings_" + suffix + "@cineswift.com";
            User saved = userRepository.save(User.builder()
                    .userFullName("Settings Customer")
                    .userDob(LocalDate.of(1995, 5, 20))
                    .userEmail(email)
                    .passwordHash(passwordEncoder.encode("Password123!"))
                    .userRole(UserRole.CUSTOMER)
                    .userAccountStatus(UserAccountStatus.ACTIVE)
                    .build());
            registry.registerUser(saved.getUserId());

            String login = String.format("""
                    { "email": "%s", "password": "Password123!" }
                    """, email);
            MvcResult res = mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(login))
                    .andExpect(status().isOk())
                    .andReturn();
            customerToken = res.getResponse().getContentAsString().split("\"accessToken\":\"")[1].split("\"")[0];
        }

        if (hostToken == null) {
            String suffix = UUID.randomUUID().toString().substring(0, 8);
            String email = "host_settings_" + suffix + "@cineswift.com";
            User saved = userRepository.save(User.builder()
                    .userFullName("Settings Host")
                    .userDob(LocalDate.of(1990, 1, 15))
                    .userEmail(email)
                    .passwordHash(passwordEncoder.encode("Password123!"))
                    .userRole(UserRole.HOST)
                    .userAccountStatus(UserAccountStatus.ACTIVE)
                    .build());
            registry.registerUser(saved.getUserId());

            String login = String.format("""
                    { "email": "%s", "password": "Password123!" }
                    """, email);
            MvcResult res = mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(login))
                    .andExpect(status().isOk())
                    .andReturn();
            hostToken = res.getResponse().getContentAsString().split("\"accessToken\":\"")[1].split("\"")[0];
        }
    }

    @AfterEach
    void tearDown() {
        // Reset reservation settings to defaults 600s/600s after tests
        reservationSettingsRepository.findById(ReservationSettings.SINGLETON_ID).ifPresent(s -> {
            s.setHoldDurationSeconds(600);
            s.setPaymentDeadlineSeconds(600);
            reservationSettingsRepository.save(s);
        });
        registry.cleanUp();
    }

    @Test
    @DisplayName("1. Unauthenticated request to GET /api/admin/reservation-settings returns 401 Unauthorized")
    void getSettings_unauthenticated_returns401() throws Exception {
        mockMvc.perform(get("/api/admin/reservation-settings"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("2. CUSTOMER request to GET /api/admin/reservation-settings returns 403 Forbidden")
    void getSettings_asCustomer_returns403() throws Exception {
        mockMvc.perform(get("/api/admin/reservation-settings")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("3. HOST request to GET /api/admin/reservation-settings returns 403 Forbidden")
    void getSettings_asHost_returns403() throws Exception {
        mockMvc.perform(get("/api/admin/reservation-settings")
                        .header("Authorization", "Bearer " + hostToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("4. ADMIN request to GET /api/admin/reservation-settings returns 200 with default 600s/600s")
    void getSettings_asAdmin_returns200WithDefaults() throws Exception {
        mockMvc.perform(get("/api/admin/reservation-settings")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.holdDurationSeconds").value(600))
                .andExpect(jsonPath("$.paymentDeadlineSeconds").value(600));
    }

    @Test
    @DisplayName("5. PUT /api/admin/reservation-settings with invalid values returns 400 Bad Request")
    void updateSettings_invalidValues_returns400() throws Exception {
        // Zero values
        String zeroPayload = """
                {
                    "holdDurationSeconds": 0,
                    "paymentDeadlineSeconds": 600
                }
                """;
        mockMvc.perform(put("/api/admin/reservation-settings")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(zeroPayload))
                .andExpect(status().isBadRequest());

        // Negative values
        String negativePayload = """
                {
                    "holdDurationSeconds": 600,
                    "paymentDeadlineSeconds": -10
                }
                """;
        mockMvc.perform(put("/api/admin/reservation-settings")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(negativePayload))
                .andExpect(status().isBadRequest());

        // Missing fields
        String missingPayload = """
                {
                    "holdDurationSeconds": 300
                }
                """;
        mockMvc.perform(put("/api/admin/reservation-settings")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(missingPayload))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("6. PUT /api/admin/reservation-settings as CUSTOMER returns 403 Forbidden")
    void updateSettings_asCustomer_returns403() throws Exception {
        String validPayload = """
                {
                    "holdDurationSeconds": 300,
                    "paymentDeadlineSeconds": 450
                }
                """;
        mockMvc.perform(put("/api/admin/reservation-settings")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validPayload))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("7. PUT /api/admin/reservation-settings as ADMIN updates singleton settings and persists")
    void updateSettings_asAdmin_updatesAndPersists() throws Exception {
        String validPayload = """
                {
                    "holdDurationSeconds": 450,
                    "paymentDeadlineSeconds": 900
                }
                """;
        mockMvc.perform(put("/api/admin/reservation-settings")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.holdDurationSeconds").value(450))
                .andExpect(jsonPath("$.paymentDeadlineSeconds").value(900));

        assertThat(reservationSettingsService.getHoldDurationSeconds()).isEqualTo(450);
        assertThat(reservationSettingsService.getPaymentDeadlineSeconds()).isEqualTo(900);
    }
}
