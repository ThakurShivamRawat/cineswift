package com.cineswift.user;

import com.cineswift.test.util.TestFixtureRegistry;
import com.cineswift.user.internal.repository.UserRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class UserRegistrationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TestFixtureRegistry registry;

    @AfterEach
    void tearDown() {
        registry.cleanUp();
    }

    private void registerUserFromResponse(MvcResult result) throws Exception {
        Number userId = JsonPath.read(result.getResponse().getContentAsString(), "$.userId");
        registry.registerUser(userId.longValue());
    }

    @Test
    @DisplayName("POST /api/users/register/customer succeeds and creates CUSTOMER account")
    void registerCustomerSuccess() throws Exception {
        String email = "customer_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        String payload = String.format("""
                {
                    "fullName": "Alice Customer",
                    "email": "%s",
                    "password": "Password123!",
                    "phoneNumber": "+1234567890",
                    "dob": "1998-04-15"
                }
                """, email);

        MvcResult result = mockMvc.perform(post("/api/users/register/customer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").isNumber())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.fullName").value("Alice Customer"))
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.accountStatus").value("ACTIVE"))
                .andReturn();
        registerUserFromResponse(result);
    }

    @Test
    @DisplayName("POST /api/users/register/host succeeds and creates HOST account")
    void registerHostSuccess() throws Exception {
        String email = "host_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        String payload = String.format("""
                {
                    "fullName": "Bob Host",
                    "email": "%s",
                    "password": "Password123!",
                    "phoneNumber": "+1987654321",
                    "dob": "1990-08-20"
                }
                """, email);

        MvcResult result = mockMvc.perform(post("/api/users/register/host")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").isNumber())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("HOST"))
                .andExpect(jsonPath("$.accountStatus").value("ACTIVE"))
                .andReturn();
        registerUserFromResponse(result);
    }

    @Test
    @DisplayName("POST /api/users/register/customer fails with 409 when email already exists")
    void registerDuplicateEmailFails() throws Exception {
        String email = "dup_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        String payload = String.format("""
                {
                    "fullName": "Charlie Dup",
                    "dob": "1995-01-01",
                    "email": "%s",
                    "password": "Password123!"
                }
                """, email);

        MvcResult result = mockMvc.perform(post("/api/users/register/customer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andReturn();
        registerUserFromResponse(result);

        mockMvc.perform(post("/api/users/register/customer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("USER_EMAIL_ALREADY_EXISTS"));
    }

    @Test
    @DisplayName("POST /api/users/register/customer fails with 400 on invalid input")
    void registerValidationErrors() throws Exception {
        String invalidPayload = """
                {
                    "fullName": "",
                    "email": "not-an-email",
                    "password": "short"
                }
                """;

        mockMvc.perform(post("/api/users/register/customer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidPayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }
}

