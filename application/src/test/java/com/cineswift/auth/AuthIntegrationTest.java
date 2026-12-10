package com.cineswift.auth;

import com.cineswift.test.util.TestFixtureRegistry;
import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
import com.cineswift.user.internal.model.User;
import com.cineswift.user.internal.repository.UserRepository;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AuthIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtDecoder jwtDecoder;

    @Autowired
    private SecretKey jwtSecretKey;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;

    @BeforeEach
    void setUp() {
        this.registry = registryProvider.getIfAvailable();
    }

    @AfterEach
    void tearDown() {
        if (registry != null) {
            registry.cleanUp();
        }
    }

    private User createTestUser(String email, UserAccountStatus status, UserRole role) {
        return createTestUser(email, "SecretPass123!", status, role);
    }

    private User createTestUser(String email, String rawPassword, UserAccountStatus status, UserRole role) {
        User user = userRepository.saveAndFlush(User.builder()
                .userFullName("Test User")
                .userDob(LocalDate.of(1995, 5, 20))
                .userEmail(email.trim().toLowerCase())
                .passwordHash(passwordEncoder.encode(rawPassword))
                .userRole(role)
                .userAccountStatus(status)
                .authVersion(0)
                .build());
        if (registry != null) {
            registry.registerUser(user.getUserId());
        }
        return user;
    }

    private String createDirectToken(Long userId, String email, String role, int authVersion, Instant issuedAt, Instant expiresAt, SecretKey key) throws Exception {
        JWTClaimsSet claimsSet = new JWTClaimsSet.Builder()
                .issuer("cineswift")
                .subject(String.valueOf(userId))
                .claim("email", email)
                .claim("role", role)
                .claim("authVersion", authVersion)
                .issueTime(java.util.Date.from(issuedAt))
                .expirationTime(java.util.Date.from(expiresAt))
                .build();

        SignedJWT signedJWT = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claimsSet);
        signedJWT.sign(new MACSigner(key.getEncoded()));
        return signedJWT.serialize();
    }

    private String loginAndGetToken(String email, String password) throws Exception {
        String loginPayload = String.format("""
                {
                    "email": "%s",
                    "password": "%s"
                }
                """, email, password);

        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginPayload))
                .andExpect(status().isOk())
                .andReturn();

        String responseBody = result.getResponse().getContentAsString();
        return responseBody.split("\"accessToken\":\"")[1].split("\"")[0];
    }

    // =========================================================================
    // 1. LOGIN AND ACCESS TOKEN TESTS
    // =========================================================================

    @Test
    @DisplayName("POST /api/auth/login succeeds for valid active admin credentials with 24-hour expiry and authVersion claim")
    void loginSuccessAdmin() throws Exception {
        String loginPayload = """
                {
                    "email": "admin@cineswift.com",
                    "password": "AdminSecret123!"
                }
                """;

        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isString())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(86400))
                .andReturn();

        String token = result.getResponse().getContentAsString().split("\"accessToken\":\"")[1].split("\"")[0];
        Jwt jwt = jwtDecoder.decode(token);
        assertThat(jwt.getClaimAsString("iss")).isEqualTo("cineswift");
        assertThat(jwt.getClaimAsString("role")).isEqualTo("ADMIN");
        assertThat((Object) jwt.getClaim("authVersion")).isNotNull();
    }

    @Test
    @DisplayName("POST /api/auth/login normalizes email with whitespace and uppercase")
    void loginNormalizesEmail() throws Exception {
        String loginPayload = """
                {
                    "email": "  ADMIN@CINESWIFT.COM  ",
                    "password": "AdminSecret123!"
                }
                """;

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isString())
                .andExpect(jsonPath("$.expiresIn").value(86400));
    }

    @Test
    @DisplayName("POST /api/auth/login fails with 401 when password is wrong")
    void loginFailsWrongPassword() throws Exception {
        String loginPayload = """
                {
                    "email": "admin@cineswift.com",
                    "password": "WrongPassword123!"
                }
                """;

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginPayload))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_INVALID_CREDENTIALS"));
    }

    @Test
    @DisplayName("POST /api/auth/login fails with 401 when email is unknown without enumerating account")
    void loginFailsUnknownEmail() throws Exception {
        String loginPayload = """
                {
                    "email": "nonexistent@cineswift.com",
                    "password": "Password123!"
                }
                """;

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginPayload))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_INVALID_CREDENTIALS"));
    }

    @Test
    @DisplayName("POST /api/auth/login fails with 401 for disabled account")
    void loginFailsDisabledAccount() throws Exception {
        String email = "disabled_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        createTestUser(email, UserAccountStatus.DISABLED, UserRole.CUSTOMER);

        String loginPayload = String.format("""
                {
                    "email": "%s",
                    "password": "SecretPass123!"
                }
                """, email);

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginPayload))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_INVALID_CREDENTIALS"));
    }

    @Test
    @DisplayName("POST /api/auth/login fails with 401 for suspended account")
    void loginFailsSuspendedAccount() throws Exception {
        String email = "suspended_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        createTestUser(email, UserAccountStatus.SUSPENDED, UserRole.CUSTOMER);

        String loginPayload = String.format("""
                {
                    "email": "%s",
                    "password": "SecretPass123!"
                }
                """, email);

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginPayload))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_INVALID_CREDENTIALS"));
    }

    // =========================================================================
    // 2. IDENTITY ENDPOINT (GET /api/auth/me)
    // =========================================================================

    @Test
    @DisplayName("GET /api/auth/me returns current user info when JWT is provided, 401 when missing or invalid")
    void getMeEndpoints() throws Exception {
        // 1. Missing token -> 401
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized());

        // 2. Invalid token -> 401
        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer invalid.token.value"))
                .andExpect(status().isUnauthorized());

        // 3. Obtain token and verify /api/auth/me
        String email = "me_test_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        User user = createTestUser(email, UserAccountStatus.ACTIVE, UserRole.CUSTOMER);

        String token = loginAndGetToken(email, "SecretPass123!");

        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(user.getUserId()))
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("CUSTOMER"));
    }

    // =========================================================================
    // 3. AUTHENTICATED PASSWORD CHANGE (PUT /api/auth/password)
    // =========================================================================

    @Test
    @DisplayName("PUT /api/auth/password succeeds with correct current password; updates hash and increments authVersion")
    void changePasswordSuccess() throws Exception {
        String email = "pwd_change_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        User user = createTestUser(email, "OriginalPass123!", UserAccountStatus.ACTIVE, UserRole.CUSTOMER);

        String token = loginAndGetToken(email, "OriginalPass123!");

        mockMvc.perform(put("/api/auth/password")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "currentPassword": "OriginalPass123!",
                                    "newPassword": "NewStrongPassword456!"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Password changed successfully"));

        // Verify in DB that password hash is BCrypt-encoded and authVersion incremented
        User reloaded = userRepository.findById(user.getUserId()).orElseThrow();
        assertThat(passwordEncoder.matches("NewStrongPassword456!", reloaded.getPasswordHash())).isTrue();
        assertThat(reloaded.getPasswordHash()).doesNotContain("NewStrongPassword456!");
        assertThat(reloaded.getAuthVersion()).isEqualTo(1);

        // Old password fails login
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("""
                                {"email": "%s", "password": "OriginalPass123!"}
                                """, email)))
                .andExpect(status().isUnauthorized());

        // New password succeeds login
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("""
                                {"email": "%s", "password": "NewStrongPassword456!"}
                                """, email)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isString());
    }

    @Test
    @DisplayName("PUT /api/auth/password rejects wrong current password and leaves DB unchanged")
    void changePasswordRejectsWrongCurrentPassword() throws Exception {
        String email = "wrong_cur_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        User user = createTestUser(email, "InitialPass123!", UserAccountStatus.ACTIVE, UserRole.CUSTOMER);

        String token = loginAndGetToken(email, "InitialPass123!");

        mockMvc.perform(put("/api/auth/password")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "currentPassword": "IncorrectPassword999!",
                                    "newPassword": "BrandNewPass888!"
                                }
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_INVALID_CREDENTIALS"));

        // Assert DB unchanged
        User reloaded = userRepository.findById(user.getUserId()).orElseThrow();
        assertThat(passwordEncoder.matches("InitialPass123!", reloaded.getPasswordHash())).isTrue();
        assertThat(reloaded.getAuthVersion()).isEqualTo(0);
    }

    @Test
    @DisplayName("PUT /api/auth/password rejects invalid new password (< 8 chars) and leaves DB unchanged")
    void changePasswordRejectsShortNewPassword() throws Exception {
        String email = "short_pwd_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        User user = createTestUser(email, "InitialPass123!", UserAccountStatus.ACTIVE, UserRole.CUSTOMER);

        String token = loginAndGetToken(email, "InitialPass123!");

        mockMvc.perform(put("/api/auth/password")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "currentPassword": "InitialPass123!",
                                    "newPassword": "short"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        User reloaded = userRepository.findById(user.getUserId()).orElseThrow();
        assertThat(reloaded.getAuthVersion()).isEqualTo(0);
    }

    @Test
    @DisplayName("PUT /api/auth/password requires authenticated caller")
    void changePasswordRequiresAuthentication() throws Exception {
        mockMvc.perform(put("/api/auth/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "currentPassword": "Pass1",
                                    "newPassword": "Password2!"
                                }
                                """))
                .andExpect(status().isUnauthorized());
    }

    // =========================================================================
    // 4. TOKEN INVALIDATION ON PASSWORD CHANGE AND ADMIN RESET
    // =========================================================================

    @Test
    @DisplayName("Password change invalidates all existing access tokens; subsequent login issues active token")
    void passwordChangeInvalidatesExistingTokens() throws Exception {
        String email = "invalidation_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        createTestUser(email, "OriginalPass123!", UserAccountStatus.ACTIVE, UserRole.CUSTOMER);

        // 1. Obtain two access tokens A and B for same account
        String tokenA = loginAndGetToken(email, "OriginalPass123!");
        String tokenB = loginAndGetToken(email, "OriginalPass123!");

        // Confirm both A and B work before password change
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isOk());

        // 2. Change password using token A
        mockMvc.perform(put("/api/auth/password")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "currentPassword": "OriginalPass123!",
                                    "newPassword": "UpdatedPassword456!"
                                }
                                """))
                .andExpect(status().isOk());

        // 3. Confirm both token A and token B are now rejected (401)
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isUnauthorized());

        // 4. Log in with new password -> obtain token C
        String tokenC = loginAndGetToken(email, "UpdatedPassword456!");

        // 5. Confirm newly issued token C works
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + tokenC))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Admin password reset invalidates existing user access tokens")
    void adminPasswordResetInvalidatesUserTokens() throws Exception {
        String adminToken = loginAndGetToken("admin@cineswift.com", "AdminSecret123!");

        String email = "admin_reset_inv_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        User user = createTestUser(email, "UserPass123!", UserAccountStatus.ACTIVE, UserRole.CUSTOMER);

        String userToken = loginAndGetToken(email, "UserPass123!");
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk());

        // Admin resets user's password
        mockMvc.perform(post("/api/users/" + user.getUserId() + "/reset-password")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"newPassword": "AdminAssignedPass456!"}
                                """))
                .andExpect(status().isOk());

        // Previous userToken is rejected immediately on next request
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isUnauthorized());

        // New password login works and token works
        String newUserToken = loginAndGetToken(email, "AdminAssignedPass456!");
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + newUserToken))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Unrelated profile updates do NOT invalidate tokens; deactivation invalidates access independently")
    void unrelatedProfileUpdateDoesNotInvalidateToken() throws Exception {
        String email = "profile_update_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        createTestUser(email, "UserPass123!", UserAccountStatus.ACTIVE, UserRole.CUSTOMER);

        String userToken = loginAndGetToken(email, "UserPass123!");

        // Add phone number (unrelated profile update)
        mockMvc.perform(patch("/api/users/me/phone-number")
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phoneNumber": "+1234555666"}
                                """))
                .andExpect(status().isOk());

        // Token still works
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk());

        // Account self-deactivation
        mockMvc.perform(delete("/api/users/me")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk());

        // After deactivation, token is rejected (independent of password change)
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isUnauthorized());
    }

    // =========================================================================
    // 5. ADDITIONAL LOGIN SCENARIOS (CUSTOMER, HOST, VALIDATION)
    // =========================================================================

    @Test
    @DisplayName("POST /api/auth/login succeeds for valid active CUSTOMER credentials")
    void loginSuccessCustomer() throws Exception {
        String email = "cust_login_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        User user = createTestUser(email, "CustomerPass123!", UserAccountStatus.ACTIVE, UserRole.CUSTOMER);

        String loginPayload = String.format("""
                {
                    "email": "%s",
                    "password": "CustomerPass123!"
                }
                """, email);

        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isString())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(86400))
                .andReturn();

        String token = result.getResponse().getContentAsString().split("\"accessToken\":\"")[1].split("\"")[0];
        Jwt jwt = jwtDecoder.decode(token);
        assertThat(jwt.getSubject()).isEqualTo(String.valueOf(user.getUserId()));
        assertThat(jwt.getClaimAsString("role")).isEqualTo("CUSTOMER");
        assertThat(jwt.getClaimAsString("email")).isEqualTo(email.toLowerCase());
    }

    @Test
    @DisplayName("POST /api/auth/login succeeds for valid active HOST credentials")
    void loginSuccessHost() throws Exception {
        String email = "host_login_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        User user = createTestUser(email, "HostPass123!", UserAccountStatus.ACTIVE, UserRole.HOST);

        String loginPayload = String.format("""
                {
                    "email": "%s",
                    "password": "HostPass123!"
                }
                """, email);

        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isString())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(86400))
                .andReturn();

        String token = result.getResponse().getContentAsString().split("\"accessToken\":\"")[1].split("\"")[0];
        Jwt jwt = jwtDecoder.decode(token);
        assertThat(jwt.getSubject()).isEqualTo(String.valueOf(user.getUserId()));
        assertThat(jwt.getClaimAsString("role")).isEqualTo("HOST");
        assertThat(jwt.getClaimAsString("email")).isEqualTo(email.toLowerCase());
    }

    @Test
    @DisplayName("POST /api/auth/login rejects blank or malformed credentials with 400 Validation Error")
    void loginFailsValidationOnBlankOrMalformedCredentials() throws Exception {
        // 1. Blank email
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "", "password": "Password123!"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // 2. Malformed email
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "not-an-email", "password": "Password123!"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // 3. Blank password
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "valid@example.com", "password": ""}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    // =========================================================================
    // 6. TOKEN SECURITY (EXPIRED, INVALID SIGNATURE, TAMPERED)
    // =========================================================================

    @Test
    @DisplayName("Expired JWT token is rejected with 401 Unauthorized")
    void expiredTokenIsRejected() throws Exception {
        String email = "expired_tok_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        User user = createTestUser(email, UserAccountStatus.ACTIVE, UserRole.CUSTOMER);

        Instant pastIssued = Instant.now().minusSeconds(7200);
        Instant pastExpiry = Instant.now().minusSeconds(3600);
        String expiredToken = createDirectToken(user.getUserId(), email, "CUSTOMER", 0, pastIssued, pastExpiry, jwtSecretKey);

        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + expiredToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_UNAUTHORIZED"));
    }

    @Test
    @DisplayName("Token signed with untrusted secret key is rejected with 401 Unauthorized")
    void invalidSignatureTokenIsRejected() throws Exception {
        String email = "bad_sig_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        User user = createTestUser(email, UserAccountStatus.ACTIVE, UserRole.CUSTOMER);

        byte[] wrongKeyBytes = "different-untrusted-secret-key-32-bytes!".getBytes(StandardCharsets.UTF_8);
        SecretKey wrongKey = new SecretKeySpec(wrongKeyBytes, "HmacSHA256");

        Instant now = Instant.now();
        String badSigToken = createDirectToken(user.getUserId(), email, "CUSTOMER", 0, now, now.plusSeconds(3600), wrongKey);

        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + badSigToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_UNAUTHORIZED"));
    }

    @Test
    @DisplayName("Tampered JWT payload without valid signature is rejected with 401 Unauthorized")
    void tamperedTokenPayloadIsRejected() throws Exception {
        String email = "tampered_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        createTestUser(email, "UserPass123!", UserAccountStatus.ACTIVE, UserRole.CUSTOMER);

        String originalToken = loginAndGetToken(email, "UserPass123!");
        String[] parts = originalToken.split("\\.");
        assertThat(parts.length).isEqualTo(3);

        // Decode payload, modify "CUSTOMER" to "ADMIN", re-encode
        String decodedPayload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
        String tamperedPayload = decodedPayload.replace("\"CUSTOMER\"", "\"ADMIN\"");
        String reEncodedPayload = Base64.getUrlEncoder().withoutPadding().encodeToString(tamperedPayload.getBytes(StandardCharsets.UTF_8));

        String tamperedToken = parts[0] + "." + reEncodedPayload + "." + parts[2];

        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + tamperedToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_UNAUTHORIZED"));
    }

    // =========================================================================
    // 7. DATABASE-BACKED AUTHORIZATION & IDENTITY DYNAMICS
    // =========================================================================

    @Test
    @DisplayName("Dynamic database role modification is immediately reflected in authenticated requests without re-issuing token")
    void databaseRoleChangeReflectedInSubsequentRequest() throws Exception {
        String email = "role_change_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        User user = createTestUser(email, "Pass123!", UserAccountStatus.ACTIVE, UserRole.CUSTOMER);

        String token = loginAndGetToken(email, "Pass123!");

        // Initially returns CUSTOMER
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("CUSTOMER"));

        // Admin upgrades user to HOST in database
        user.setUserRole(UserRole.HOST);
        userRepository.saveAndFlush(user);

        // Next request with same token immediately reflects authoritative HOST role from DB
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("HOST"));
    }

    @Test
    @DisplayName("Changing user account status to SUSPENDED immediately invalidates existing token")
    void databaseStatusChangeToSuspendedInvalidatesExistingToken() throws Exception {
        String email = "suspend_dyn_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        User user = createTestUser(email, "Pass123!", UserAccountStatus.ACTIVE, UserRole.CUSTOMER);

        String token = loginAndGetToken(email, "Pass123!");

        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        // Account is suspended in database
        user.setUserAccountStatus(UserAccountStatus.SUSPENDED);
        userRepository.saveAndFlush(user);

        // Existing token is rejected immediately
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Non-admin users cannot reset passwords for other users (403 Forbidden)")
    void unauthorizedUserCannotResetAnotherUsersPassword() throws Exception {
        String emailA = "user_a_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        String emailB = "user_b_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        createTestUser(emailA, "Pass123!", UserAccountStatus.ACTIVE, UserRole.CUSTOMER);
        User userB = createTestUser(emailB, "Pass123!", UserAccountStatus.ACTIVE, UserRole.CUSTOMER);

        String tokenA = loginAndGetToken(emailA, "Pass123!");

        mockMvc.perform(post("/api/users/" + userB.getUserId() + "/reset-password")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"newPassword": "HackedPassword123!"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    @DisplayName("Admin cannot reset password for another administrator (409 Conflict)")
    void adminCannotResetAnotherAdminPassword() throws Exception {
        String adminToken = loginAndGetToken("admin@cineswift.com", "AdminSecret123!");

        String secondAdminEmail = "admin2_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        User secondAdmin = createTestUser(secondAdminEmail, "Admin2Pass123!", UserAccountStatus.ACTIVE, UserRole.ADMIN);

        mockMvc.perform(post("/api/users/" + secondAdmin.getUserId() + "/reset-password")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"newPassword": "NewAdminPass123!"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Cannot reset password for another administrator")));
    }

    @Test
    @DisplayName("Authenticated user changing password operates only on their own identity")
    void userCannotChangeAnotherUsersPassword() throws Exception {
        String emailA = "actor_a_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        String emailB = "victim_b_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        User userA = createTestUser(emailA, "PassA123!", UserAccountStatus.ACTIVE, UserRole.CUSTOMER);
        User userB = createTestUser(emailB, "PassB123!", UserAccountStatus.ACTIVE, UserRole.CUSTOMER);

        String tokenA = loginAndGetToken(emailA, "PassA123!");

        // User A changes password via PUT /api/auth/password
        mockMvc.perform(put("/api/auth/password")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "currentPassword": "PassA123!",
                                    "newPassword": "NewPassA123!"
                                }
                                """))
                .andExpect(status().isOk());

        // User A's password changed and authVersion incremented
        User reloadedA = userRepository.findById(userA.getUserId()).orElseThrow();
        assertThat(reloadedA.getAuthVersion()).isEqualTo(1);
        assertThat(passwordEncoder.matches("NewPassA123!", reloadedA.getPasswordHash())).isTrue();

        // User B's password and authVersion remain completely unaffected
        User reloadedB = userRepository.findById(userB.getUserId()).orElseThrow();
        assertThat(reloadedB.getAuthVersion()).isEqualTo(0);
        assertThat(passwordEncoder.matches("PassB123!", reloadedB.getPasswordHash())).isTrue();
    }

    // =========================================================================
    // 8. ACCOUNT STATUS LIFECYCLE AND JWT INVALIDATION
    // =========================================================================

    @Test
    @DisplayName("Test A — HOST self-disable increments authVersion; old JWT rejected even after admin reactivation; fresh login works")
    void hostSelfDisableIncrementsAuthVersionAndInvalidatesOldTokensPermanently() throws Exception {
        String hostEmail = "host_disable_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        User host = createTestUser(hostEmail, "HostSecret123!", UserAccountStatus.ACTIVE, UserRole.HOST);
        assertThat(host.getAuthVersion()).isEqualTo(0);

        // 1. Authenticate and obtain JWT
        String hostToken = loginAndGetToken(hostEmail, "HostSecret123!");
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + hostToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(host.getUserId()));

        // 2. Self-disable the HOST
        mockMvc.perform(delete("/api/users/me")
                        .header("Authorization", "Bearer " + hostToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountStatus").value("DISABLED"));

        // 3. Verify authVersion increased in database
        User disabledHost = userRepository.findById(host.getUserId()).orElseThrow();
        assertThat(disabledHost.getUserAccountStatus()).isEqualTo(UserAccountStatus.DISABLED);
        assertThat(disabledHost.getAuthVersion()).isEqualTo(1);

        // 4. Verify old JWT receives HTTP 401
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + hostToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_UNAUTHORIZED"));

        // 5. Admin reactivates the HOST
        String adminToken = loginAndGetToken("admin@cineswift.com", "AdminSecret123!");
        mockMvc.perform(put("/api/users/" + host.getUserId() + "/reactivate")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountStatus").value("ACTIVE"));

        // 6. Verify account is ACTIVE and authVersion was incremented again upon reactivation
        User reactivatedHost = userRepository.findById(host.getUserId()).orElseThrow();
        assertThat(reactivatedHost.getUserAccountStatus()).isEqualTo(UserAccountStatus.ACTIVE);
        assertThat(reactivatedHost.getAuthVersion()).isEqualTo(2);

        // 7. Verify the original JWT STILL receives HTTP 401 (authVersion mismatch)
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + hostToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_UNAUTHORIZED"));

        // 8. Perform a fresh login and verify new JWT works
        String freshHostToken = loginAndGetToken(hostEmail, "HostSecret123!");
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + freshHostToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(host.getUserId()))
                .andExpect(jsonPath("$.role").value("HOST"));
    }

    @Test
    @DisplayName("Test B — ADMIN suspension increments authVersion; old JWT rejected even after reactivation; fresh login works")
    void adminSuspendIncrementsAuthVersionAndInvalidatesOldTokensPermanently() throws Exception {
        String adminToken = loginAndGetToken("admin@cineswift.com", "AdminSecret123!");
        String userEmail = "admin_susp_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        User user = createTestUser(userEmail, "UserPass123!", UserAccountStatus.ACTIVE, UserRole.CUSTOMER);
        assertThat(user.getAuthVersion()).isEqualTo(0);

        // 1. Authenticate and obtain JWT
        String userToken = loginAndGetToken(userEmail, "UserPass123!");
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk());

        // 2. ADMIN suspends the user
        mockMvc.perform(put("/api/users/" + user.getUserId() + "/suspend")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountStatus").value("SUSPENDED"));

        // 3. Verify authVersion increased in database
        User suspendedUser = userRepository.findById(user.getUserId()).orElseThrow();
        assertThat(suspendedUser.getUserAccountStatus()).isEqualTo(UserAccountStatus.SUSPENDED);
        assertThat(suspendedUser.getAuthVersion()).isEqualTo(1);

        // 4. Verify old JWT receives HTTP 401
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_UNAUTHORIZED"));

        // 5. ADMIN reactivates the account
        mockMvc.perform(put("/api/users/" + user.getUserId() + "/reactivate")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountStatus").value("ACTIVE"));

        // 6. Verify account is ACTIVE and authVersion was incremented again upon reactivation
        User reactivatedUser = userRepository.findById(user.getUserId()).orElseThrow();
        assertThat(reactivatedUser.getUserAccountStatus()).isEqualTo(UserAccountStatus.ACTIVE);
        assertThat(reactivatedUser.getAuthVersion()).isEqualTo(2);

        // 7. Verify the original JWT STILL receives HTTP 401
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_UNAUTHORIZED"));

        // 8. Fresh login succeeds and new token works
        String freshUserToken = loginAndGetToken(userEmail, "UserPass123!");
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + freshUserToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(user.getUserId()))
                .andExpect(jsonPath("$.role").value("CUSTOMER"));
    }

    @Test
    @DisplayName("Test C — ADMIN soft-deletion increments authVersion; old JWT rejected even after reactivation; fresh login works")
    void adminSoftDeleteIncrementsAuthVersionAndInvalidatesOldTokensPermanently() throws Exception {
        String adminToken = loginAndGetToken("admin@cineswift.com", "AdminSecret123!");
        String userEmail = "admin_del_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        User user = createTestUser(userEmail, "UserPass123!", UserAccountStatus.ACTIVE, UserRole.CUSTOMER);
        assertThat(user.getAuthVersion()).isEqualTo(0);

        // 1. Authenticate and obtain JWT
        String userToken = loginAndGetToken(userEmail, "UserPass123!");
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk());

        // 2. ADMIN soft-deletes the user
        mockMvc.perform(delete("/api/users/" + user.getUserId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountStatus").value("DISABLED"));

        // 3. Verify authVersion increased in database
        User deletedUser = userRepository.findById(user.getUserId()).orElseThrow();
        assertThat(deletedUser.getUserAccountStatus()).isEqualTo(UserAccountStatus.DISABLED);
        assertThat(deletedUser.getAuthVersion()).isEqualTo(1);

        // 4. Verify old JWT is rejected
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_UNAUTHORIZED"));

        // 5. Admin reactivates the account
        mockMvc.perform(put("/api/users/" + user.getUserId() + "/reactivate")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountStatus").value("ACTIVE"));

        // 6. Verify account is ACTIVE and authVersion incremented to 2
        User reactivatedUser = userRepository.findById(user.getUserId()).orElseThrow();
        assertThat(reactivatedUser.getUserAccountStatus()).isEqualTo(UserAccountStatus.ACTIVE);
        assertThat(reactivatedUser.getAuthVersion()).isEqualTo(2);

        // 7. Verify the original JWT remains invalid
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_UNAUTHORIZED"));

        // 8. Fresh login succeeds and new token works
        String freshUserToken = loginAndGetToken(userEmail, "UserPass123!");
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + freshUserToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(user.getUserId()));
    }

    @Test
    @DisplayName("Test D — Account status operations are idempotent: no-op status transitions do not increment authVersion")
    void statusOperationsAreIdempotentAndDoNotIncrementAuthVersion() throws Exception {
        String adminToken = loginAndGetToken("admin@cineswift.com", "AdminSecret123!");
        String email = "idempotent_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        User user = createTestUser(email, "SecretPass123!", UserAccountStatus.ACTIVE, UserRole.CUSTOMER);
        assertThat(user.getAuthVersion()).isEqualTo(0);

        // 1. Reactivating an already ACTIVE account does not increment authVersion (0 -> 0)
        mockMvc.perform(put("/api/users/" + user.getUserId() + "/reactivate")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountStatus").value("ACTIVE"));
        User checkActive = userRepository.findById(user.getUserId()).orElseThrow();
        assertThat(checkActive.getAuthVersion()).isEqualTo(0);

        // 2. Suspend transition (ACTIVE -> SUSPENDED) increments authVersion to 1
        mockMvc.perform(put("/api/users/" + user.getUserId() + "/suspend")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountStatus").value("SUSPENDED"));
        User checkSuspended1 = userRepository.findById(user.getUserId()).orElseThrow();
        assertThat(checkSuspended1.getAuthVersion()).isEqualTo(1);

        // 3. Repeated suspend (SUSPENDED -> SUSPENDED) does NOT increment authVersion (1 -> 1)
        mockMvc.perform(put("/api/users/" + user.getUserId() + "/suspend")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountStatus").value("SUSPENDED"));
        User checkSuspended2 = userRepository.findById(user.getUserId()).orElseThrow();
        assertThat(checkSuspended2.getAuthVersion()).isEqualTo(1);

        // 4. Soft-delete transition (SUSPENDED -> DISABLED) increments authVersion to 2
        mockMvc.perform(delete("/api/users/" + user.getUserId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountStatus").value("DISABLED"));
        User checkDisabled1 = userRepository.findById(user.getUserId()).orElseThrow();
        assertThat(checkDisabled1.getAuthVersion()).isEqualTo(2);

        // 5. Repeated soft-delete (DISABLED -> DISABLED) does NOT increment authVersion (2 -> 2)
        mockMvc.perform(delete("/api/users/" + user.getUserId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountStatus").value("DISABLED"));
        User checkDisabled2 = userRepository.findById(user.getUserId()).orElseThrow();
        assertThat(checkDisabled2.getAuthVersion()).isEqualTo(2);
    }
}
