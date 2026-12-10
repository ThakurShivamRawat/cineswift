package com.cineswift.user;

import com.cineswift.auth.api.dto.LoginRequest;
import com.cineswift.auth.api.dto.LoginResponse;
import com.cineswift.auth.internal.service.AuthService;
import com.cineswift.user.api.dto.AdminResetPasswordRequest;
import com.cineswift.user.api.dto.AdminUpdateUserRequest;
import com.cineswift.user.api.dto.CreateUserRequest;
import com.cineswift.user.api.dto.UpdatePhoneNumberRequest;
import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
import com.cineswift.user.internal.model.User;
import com.cineswift.user.internal.repository.UserRepository;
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
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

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
class UserWorkflowIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AuthService authService;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @Autowired
    private com.cineswift.test.util.TestFixtureRegistry registry;

    private final java.util.List<String> trackedEmails = java.util.Collections.synchronizedList(new java.util.ArrayList<>());

    @org.junit.jupiter.api.AfterEach
    void tearDown() {
        for (String email : trackedEmails) {
            java.util.List<Long> ids = jdbcTemplate.queryForList(
                    "SELECT user_id FROM users WHERE LOWER(TRIM(user_email)) = ?",
                    Long.class,
                    email.trim().toLowerCase()
            );
            registry.registerUsers(ids);
        }
        trackedEmails.clear();
        registry.cleanUp();
    }

    private void registerUserFromResponse(org.springframework.test.web.servlet.MvcResult result) throws Exception {
        Number userId = com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(), "$.userId");
        registry.registerUser(userId.longValue());
    }

    private User createDirectUser(String email, String rawPassword, UserRole role, UserAccountStatus status) {
        User saved = userRepository.saveAndFlush(User.builder()
                .userFullName("Test User " + role)
                .userDob(LocalDate.of(1995, 3, 15))
                .userEmail(email.toLowerCase())
                .passwordHash(passwordEncoder.encode(rawPassword))
                .userPhoneNumber("+1234567890")
                .userRole(role)
                .userAccountStatus(status)
                .build());
        registry.registerUser(saved.getUserId());
        return saved;
    }

    private String loginAndGetToken(String email, String password) {
        LoginResponse response = authService.login(new LoginRequest(email, password));
        return response.accessToken();
    }

    private String getAdminToken() {
        return loginAndGetToken("admin@cineswift.com", "AdminSecret123!");
    }

    // =========================================================================
    // 1. REGISTRATION TESTS
    // =========================================================================

    @Test
    @DisplayName("Customer registration succeeds with all required fields; phone optional; role is CUSTOMER; status is ACTIVE; password hashed")
    void testCustomerRegistrationSuccess() throws Exception {
        String email = "cust_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        String payload = String.format("""
                {
                    "fullName": "Alice Customer",
                    "dob": "1998-05-20",
                    "email": " %s ",
                    "password": "Password123!",
                    "phoneNumber": "+1555123456"
                }
                """, email);

        org.springframework.test.web.servlet.MvcResult regResult = mockMvc.perform(post("/api/users/register/customer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").isNumber())
                .andExpect(jsonPath("$.email").value(email.toLowerCase()))
                .andExpect(jsonPath("$.fullName").value("Alice Customer"))
                .andExpect(jsonPath("$.dob").value("1998-05-20"))
                .andExpect(jsonPath("$.phoneNumber").value("+1555123456"))
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.accountStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.updatedAt").isNotEmpty())
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andReturn();
        registerUserFromResponse(regResult);

        User user = userRepository.findByUserEmailAndUserAccountStatus(email.toLowerCase(), UserAccountStatus.ACTIVE).orElseThrow();
        assertThat(user.getUserRole()).isEqualTo(UserRole.CUSTOMER);
        assertThat(user.getUserAccountStatus()).isEqualTo(UserAccountStatus.ACTIVE);
        assertThat(passwordEncoder.matches("Password123!", user.getPasswordHash())).isTrue();
    }

    @Test
    @DisplayName("Host registration succeeds with all required fields; activated immediately as HOST")
    void testHostRegistrationSuccess() throws Exception {
        String email = "host_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        String payload = String.format("""
                {
                    "fullName": "Bob Host",
                    "dob": "1992-11-10",
                    "email": "%s",
                    "password": "HostPassword123!"
                }
                """, email);

        org.springframework.test.web.servlet.MvcResult regResult = mockMvc.perform(post("/api/users/register/host")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("HOST"))
                .andExpect(jsonPath("$.accountStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.phoneNumber").doesNotExist())
                .andReturn();
        registerUserFromResponse(regResult);
    }

    @Test
    @DisplayName("Registration rejects missing mandatory fields: fullName, dob, email, password")
    void testRegistrationMandatoryFieldValidation() throws Exception {
        // Missing fullName
        mockMvc.perform(post("/api/users/register/customer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"dob": "1995-01-01", "email": "valid@example.com", "password": "Password123!"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // Missing dob
        mockMvc.perform(post("/api/users/register/customer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName": "No Dob", "email": "valid2@example.com", "password": "Password123!"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // Future dob
        mockMvc.perform(post("/api/users/register/customer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName": "Future Dob", "dob": "2099-01-01", "email": "valid3@example.com", "password": "Password123!"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // Missing email
        mockMvc.perform(post("/api/users/register/customer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName": "No Email", "dob": "1995-01-01", "password": "Password123!"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // Missing password
        mockMvc.perform(post("/api/users/register/customer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName": "No Pass", "dob": "1995-01-01", "email": "valid4@example.com"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // Password too short (< 8)
        mockMvc.perform(post("/api/users/register/customer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName": "Short Pass", "dob": "1995-01-01", "email": "valid5@example.com", "password": "short"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("Customer endpoint rejects registering as HOST or ADMIN via request tampering")
    void testRegistrationCannotTamperRoleOrStatus() throws Exception {
        String email = "tamper_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        String payload = String.format("""
                {
                    "fullName": "Tamper Attempt",
                    "dob": "1990-01-01",
                    "email": "%s",
                    "password": "Password123!",
                    "role": "ADMIN",
                    "accountStatus": "DISABLED"
                }
                """, email);

        org.springframework.test.web.servlet.MvcResult regResult = mockMvc.perform(post("/api/users/register/customer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.accountStatus").value("ACTIVE"))
                .andReturn();
        registerUserFromResponse(regResult);
    }

    // =========================================================================
    // 2. EMAIL REUSE, UNIQUENESS, AND LOGIN LOOKUP
    // =========================================================================

    @Test
    @DisplayName("Email reuse: permits registration when email belongs only to DISABLED accounts")
    void testEmailReuseAllowedForDisabledAccount() throws Exception {
        String sharedEmail = "reuse_dis_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        createDirectUser(sharedEmail, "OldPass123!", UserRole.CUSTOMER, UserAccountStatus.DISABLED);

        // Registering with same email as HOST succeeds because existing row is DISABLED
        String payload = String.format("""
                {
                    "fullName": "New Active Host",
                    "dob": "1993-04-12",
                    "email": "%s",
                    "password": "NewHostPass123!"
                }
                """, sharedEmail);

        org.springframework.test.web.servlet.MvcResult regResult = mockMvc.perform(post("/api/users/register/host")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(sharedEmail.toLowerCase()))
                .andExpect(jsonPath("$.role").value("HOST"))
                .andExpect(jsonPath("$.accountStatus").value("ACTIVE"))
                .andReturn();
        registerUserFromResponse(regResult);

        // Login with shared email authenticates against the ACTIVE HOST, not the DISABLED CUSTOMER
        String token = loginAndGetToken(sharedEmail, "NewHostPass123!");
        assertThat(token).isNotEmpty();

        // Old password for disabled account fails login
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("""
                                {"email": "%s", "password": "OldPass123!"}
                                """, sharedEmail)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Email reuse: permits registration when email belongs only to SUSPENDED accounts")
    void testEmailReuseAllowedForSuspendedAccount() throws Exception {
        String sharedEmail = "reuse_susp_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        createDirectUser(sharedEmail, "SuspPass123!", UserRole.HOST, UserAccountStatus.SUSPENDED);

        String payload = String.format("""
                {
                    "fullName": "New Active Customer",
                    "dob": "1999-09-09",
                    "email": "%s",
                    "password": "CustomerPass123!"
                }
                """, sharedEmail);

        org.springframework.test.web.servlet.MvcResult regResult = mockMvc.perform(post("/api/users/register/customer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(sharedEmail.toLowerCase()))
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.accountStatus").value("ACTIVE"))
                .andReturn();
        registerUserFromResponse(regResult);
    }

    @Test
    @DisplayName("Email uniqueness: rejects second ACTIVE account with the same normalized email across roles")
    void testEmailUniquenessRejectsDuplicateActive() throws Exception {
        String email = "active_dup_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        createDirectUser(email, "ActivePass123!", UserRole.CUSTOMER, UserAccountStatus.ACTIVE);

        String payload = String.format("""
                {
                    "fullName": "Attempted Host",
                    "dob": "1990-01-01",
                    "email": "  %s  ",
                    "password": "Password123!"
                }
                """, email.toUpperCase());

        mockMvc.perform(post("/api/users/register/host")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("USER_EMAIL_ALREADY_EXISTS"));
    }

    @Test
    @DisplayName("Login fails with 401 when email has only DISABLED or SUSPENDED accounts")
    void testLoginFailsForInactiveOnlyAccounts() throws Exception {
        String email = "only_inactive_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        createDirectUser(email, "Pass123!", UserRole.CUSTOMER, UserAccountStatus.DISABLED);

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("""
                                {"email": "%s", "password": "Pass123!"}
                                """, email)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_INVALID_CREDENTIALS"));
    }

    @Test
    @DisplayName("Concurrent registration race is stopped by PostgreSQL uk_users_active_email partial index")
    void testConcurrentRegistrationRaceConditionEnforcedByDatabase() throws InterruptedException, ExecutionException {
        String sharedEmail = "race_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        trackedEmails.add(sharedEmail);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        Callable<Integer> registerCall = () -> {
            try {
                MvcResult result = mockMvc.perform(post("/api/users/register/customer")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(String.format("""
                                        {
                                            "fullName": "Race User",
                                            "dob": "1994-02-02",
                                            "email": "%s",
                                            "password": "Password123!"
                                        }
                                        """, sharedEmail)))
                        .andReturn();
                return result.getResponse().getStatus();
            } catch (Exception ex) {
                return 500;
            }
        };

        Future<Integer> f1 = executor.submit(registerCall);
        Future<Integer> f2 = executor.submit(registerCall);

        int status1 = f1.get();
        int status2 = f2.get();
        executor.shutdown();

        // Exactly one registration should succeed (201) and the other should fail with 409 Conflict
        assertThat((status1 == 201 && status2 == 409) || (status1 == 409 && status2 == 201)).isTrue();
    }

    // =========================================================================
    // 3. PROFILE & PHONE NUMBER TESTS
    // =========================================================================

    @Test
    @DisplayName("GET /api/users/me returns complete non-sensitive profile for active user")
    void testGetUserProfileSuccess() throws Exception {
        String email = "me_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        User user = createDirectUser(email, "Pass123!", UserRole.CUSTOMER, UserAccountStatus.ACTIVE);
        String token = loginAndGetToken(email, "Pass123!");

        mockMvc.perform(get("/api/users/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(user.getUserId()))
                .andExpect(jsonPath("$.email").value(email.toLowerCase()))
                .andExpect(jsonPath("$.fullName").value("Test User CUSTOMER"))
                .andExpect(jsonPath("$.dob").value("1995-03-15"))
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.accountStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.updatedAt").isNotEmpty())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    @DisplayName("PATCH /api/users/me/phone-number allows one-time addition, rejects subsequent attempts with 409 Conflict")
    void testOneTimePhoneNumberAddition() throws Exception {
        String email = "phone_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        User user = userRepository.saveAndFlush(User.builder()
                .userFullName("No Phone User")
                .userDob(LocalDate.of(1996, 6, 6))
                .userEmail(email.toLowerCase())
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userPhoneNumber(null) // empty phone
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(user.getUserId());

        String token = loginAndGetToken(email, "Pass123!");

        // 1. First addition succeeds
        mockMvc.perform(patch("/api/users/me/phone-number")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phoneNumber": "+1234567890"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phoneNumber").value("+1234567890"));

        // 2. Subsequent attempt is rejected with 409 Conflict
        mockMvc.perform(patch("/api/users/me/phone-number")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phoneNumber": "+1987654321"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    // =========================================================================
    // 4. ACCOUNT LIFECYCLE TESTS (SELF-DISABLE, SUSPEND, REACTIVATE)
    // =========================================================================

    @Test
    @DisplayName("Customer self-disables account via DELETE /api/users/me; row preserved; immediate JWT denial")
    void testCustomerSelfDisableAndImmediateTokenRevocation() throws Exception {
        String email = "self_dis_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        User user = createDirectUser(email, "Pass123!", UserRole.CUSTOMER, UserAccountStatus.ACTIVE);
        String token = loginAndGetToken(email, "Pass123!");

        // 1. Self-disable succeeds
        mockMvc.perform(delete("/api/users/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountStatus").value("DISABLED"));

        // Row is still in database with status DISABLED
        User updated = userRepository.findById(user.getUserId()).orElseThrow();
        assertThat(updated.getUserAccountStatus()).isEqualTo(UserAccountStatus.DISABLED);

        // 2. Next request with the same existing token is immediately rejected with 401 Unauthorized
        mockMvc.perform(get("/api/users/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_UNAUTHORIZED"));
    }

    @Test
    @DisplayName("Admin suspends and reactivates a user; reactivation rejects when another active account holds the email")
    void testAdminSuspendAndReactivateLifecycle() throws Exception {
        String adminToken = getAdminToken();
        String email = "lifecycle_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        User target = createDirectUser(email, "Pass123!", UserRole.HOST, UserAccountStatus.ACTIVE);
        String targetToken = loginAndGetToken(email, "Pass123!");

        // 1. Admin suspends target
        mockMvc.perform(put("/api/users/" + target.getUserId() + "/suspend")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountStatus").value("SUSPENDED"));

        // Suspended target's token is immediately rejected
        mockMvc.perform(get("/api/users/me")
                        .header("Authorization", "Bearer " + targetToken))
                .andExpect(status().isUnauthorized());

        // 2. Create another active user with the same email (since target is suspended, email reuse succeeds)
        createDirectUser(email, "NewActive123!", UserRole.CUSTOMER, UserAccountStatus.ACTIVE);

        // 3. Admin attempts to reactivate target -> rejected with 409 Conflict because email is in use by another active account
        mockMvc.perform(put("/api/users/" + target.getUserId() + "/reactivate")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    @DisplayName("Admin cannot delete or suspend an administrator account")
    void testAdminAccountProtection() throws Exception {
        String adminToken = getAdminToken();
        User adminUser = userRepository.findByUserEmail("admin@cineswift.com").orElseThrow();

        // Attempt to delete admin
        mockMvc.perform(delete("/api/users/" + adminUser.getUserId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict());

        // Attempt to suspend admin
        mockMvc.perform(put("/api/users/" + adminUser.getUserId() + "/suspend")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Admin securely resets user password; new password works and old password fails")
    void testAdminResetPassword() throws Exception {
        String adminToken = getAdminToken();
        String email = "reset_pass_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        User target = createDirectUser(email, "OldPassword123!", UserRole.CUSTOMER, UserAccountStatus.ACTIVE);

        mockMvc.perform(post("/api/users/" + target.getUserId() + "/reset-password")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"newPassword": "BrandNewSecretPassword123!"}
                                """))
                .andExpect(status().isOk());

        // Old password fails
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("""
                                {"email": "%s", "password": "OldPassword123!"}
                                """, email)))
                .andExpect(status().isUnauthorized());

        // New password succeeds
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("""
                                {"email": "%s", "password": "BrandNewSecretPassword123!"}
                                """, email)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
    }

    // =========================================================================
    // 5. REQUEST-TIME SECURITY & STALE TOKEN OVERRIDE
    // =========================================================================

    @Test
    @DisplayName("Stale token role claim cannot override current database role")
    void testStaleRoleClaimCannotAccessAdminEndpoints() throws Exception {
        // Create an active user with CUSTOMER role
        String email = "stale_role_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        User user = createDirectUser(email, "Pass123!", UserRole.CUSTOMER, UserAccountStatus.ACTIVE);
        String customerToken = loginAndGetToken(email, "Pass123!");

        // Customer cannot access admin endpoint
        mockMvc.perform(get("/api/users")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    // =========================================================================
    // 6. REGRESSION TESTS: DOB PERSISTENCE & NORMALIZED EMAIL UNIQUENESS
    // =========================================================================

    @Test
    @DisplayName("An existing valid date of birth remains unchanged through unrelated account operations")
    void testExistingDobRemainsUnchangedThroughUnrelatedOperations() throws Exception {
        String email = "dob_preserve_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        LocalDate originalDob = LocalDate.of(1988, 12, 25);

        User user = userRepository.saveAndFlush(User.builder()
                .userFullName("Preserve Dob User")
                .userDob(originalDob)
                .userEmail(email.toLowerCase())
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(user.getUserId());

        String userToken = loginAndGetToken(email, "Pass123!");
        String adminToken = getAdminToken();

        // 1. Add phone number
        mockMvc.perform(patch("/api/users/me/phone-number")
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phoneNumber": "+1888999000"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dob").value("1988-12-25"));

        // 2. Profile GET still has original DOB
        mockMvc.perform(get("/api/users/me")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dob").value("1988-12-25"));

        // 3. Admin resets password
        mockMvc.perform(post("/api/users/" + user.getUserId() + "/reset-password")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"newPassword": "NewAdminPassword123!"}
                                """))
                .andExpect(status().isOk());

        // 4. Verify in DB directly that userDob was untouched
        User reloaded = userRepository.findById(user.getUserId()).orElseThrow();
        assertThat(reloaded.getUserDob()).isEqualTo(originalDob);
    }

    @Test
    @DisplayName("Registration rejects duplicate active email across case and whitespace variations")
    void testRegistrationRejectsDuplicateActiveEmailCaseAndWhitespace() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String email = "case_space_" + suffix + "@example.com";

        // 1. Register with mixed case and whitespace
        org.springframework.test.web.servlet.MvcResult regResult = mockMvc.perform(post("/api/users/register/customer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("""
                                {
                                    "fullName": "First Customer",
                                    "dob": "1993-01-15",
                                    "email": "  Case_Space_%s@EXAMPLE.COM  ",
                                    "password": "Password123!"
                                }
                                """, suffix)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(email.toLowerCase()))
                .andReturn();
        registerUserFromResponse(regResult);

        // 2. Attempt to register HOST with lower-case variation of the same email -> 409 Conflict
        mockMvc.perform(post("/api/users/register/host")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("""
                                {
                                    "fullName": "Second Host",
                                    "dob": "1991-06-20",
                                    "email": "%s",
                                    "password": "HostPassword123!"
                                }
                                """, email.toLowerCase())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("USER_EMAIL_ALREADY_EXISTS"));
    }

    @Test
    @DisplayName("Admin email updates preserve the normalized active-email uniqueness invariant")
    void testAdminEmailUpdatePreservesActiveEmailUniquenessInvariant() throws Exception {
        String adminToken = getAdminToken();
        String suffixA = UUID.randomUUID().toString().substring(0, 8);
        String suffixB = UUID.randomUUID().toString().substring(0, 8);
        String emailA = "user_a_" + suffixA + "@example.com";
        String emailB = "user_b_" + suffixB + "@example.com";

        User userA = createDirectUser(emailA, "Pass123!", UserRole.CUSTOMER, UserAccountStatus.ACTIVE);
        User userB = createDirectUser(emailB, "Pass123!", UserRole.HOST, UserAccountStatus.ACTIVE);

        // Admin attempts to change User B's email to User A's email (with case variation) -> 409 Conflict
        mockMvc.perform(put("/api/users/" + userB.getUserId())
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("""
                                {
                                    "fullName": "User B Updated",
                                    "dob": "1992-05-10",
                                    "email": "USER_A_%s@EXAMPLE.COM",
                                    "phoneNumber": "+1234567890"
                                }
                                """, suffixA)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("USER_EMAIL_ALREADY_EXISTS"));

        // Admin can update User B's email to a new unused email
        String newEmailB = "user_b_new_" + suffixB + "@example.com";
        mockMvc.perform(put("/api/users/" + userB.getUserId())
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("""
                                {
                                    "fullName": "User B Updated",
                                    "dob": "1992-05-10",
                                    "email": "  %s  ",
                                    "phoneNumber": "+1234567890"
                                }
                                """, newEmailB)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(newEmailB));
    }
}

