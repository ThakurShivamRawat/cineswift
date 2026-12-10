package com.cineswift.user;

import com.cineswift.common.util.DatabaseConstraintUtils;
import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
import com.cineswift.user.internal.model.User;
import com.cineswift.test.util.TestFixtureRegistry;
import com.cineswift.user.internal.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class DatabaseConstraintsIntegrationTest {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TestFixtureRegistry registry;

    @AfterEach
    void tearDown() {
        registry.cleanUp();
    }

    @Test
    @DisplayName("PostgreSQL uk_users_active_email partial unique index is enforced on duplicate active email save")
    void activeEmailUniquenessConstraintEnforced() {
        String email = "db_constraint_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";

        User user1 = User.builder()
                .userFullName("User One")
                .userDob(LocalDate.of(1995, 1, 1))
                .userEmail(email)
                .passwordHash("hash1")
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build();
        userRepository.saveAndFlush(user1);
        registry.registerUser(user1.getUserId());

        User user2 = User.builder()
                .userFullName("User Two")
                .userDob(LocalDate.of(1992, 2, 2))
                .userEmail(email)
                .passwordHash("hash2")
                .userRole(UserRole.HOST)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build();

        assertThatThrownBy(() -> userRepository.saveAndFlush(user2))
                .isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(ex -> assertThat(DatabaseConstraintUtils.isConstraintViolation(ex, "uk_users_active_email")).isTrue());
    }

    @Test
    @DisplayName("PostgreSQL permits email reuse between DISABLED account and ACTIVE account")
    void emailReuseBetweenDisabledAndActivePermitted() {
        String email = "db_reuse_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";

        User disabledUser = User.builder()
                .userFullName("Disabled User")
                .userDob(LocalDate.of(1990, 5, 10))
                .userEmail(email)
                .passwordHash("hash1")
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.DISABLED)
                .build();
        userRepository.saveAndFlush(disabledUser);
        registry.registerUser(disabledUser.getUserId());

        User activeUser = User.builder()
                .userFullName("Active User")
                .userDob(LocalDate.of(1998, 7, 15))
                .userEmail(email)
                .passwordHash("hash2")
                .userRole(UserRole.HOST)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build();

        User savedActive = userRepository.saveAndFlush(activeUser);
        registry.registerUser(savedActive.getUserId());
        assertThat(savedActive.getUserId()).isNotNull();
        assertThat(savedActive.getUserEmail()).isEqualTo(email);
    }

    @Test
    @DisplayName("PostgreSQL NOT NULL constraint is enforced on null email")
    void nullEmailConstraintEnforced() {
        User user = User.builder()
                .userFullName("User No Email")
                .userDob(LocalDate.of(1995, 1, 1))
                .userEmail(null)
                .passwordHash("hash")
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build();

        assertThatThrownBy(() -> userRepository.saveAndFlush(user))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("PostgreSQL NOT NULL constraint is enforced on null dob")
    void nullDobConstraintEnforced() {
        String email = "no_dob_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        User user = User.builder()
                .userFullName("User No Dob")
                .userDob(null)
                .userEmail(email)
                .passwordHash("hash")
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build();

        assertThatThrownBy(() -> userRepository.saveAndFlush(user))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("Database column user_dob has no default: raw SQL INSERT omitting user_dob fails NOT NULL constraint")
    void rawInsertOmittingDobFailsDatabaseNotNullConstraintWithoutDefault() {
        String email = "raw_no_dob_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        assertThatThrownBy(() -> jdbcTemplate.execute(String.format(
                "INSERT INTO users (user_email, password_hash, user_full_name, user_role, user_account_status, created_at, updated_at) " +
                "VALUES ('%s', 'hash', 'No Dob Raw', 'CUSTOMER', 'ACTIVE', NOW(), NOW())",
                email)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("user_dob");
    }

    @Test
    @DisplayName("User entity builder does not fabricate a synthetic date of birth default")
    void userEntityBuilderDoesNotFabricateDateOfBirthDefault() {
        User user = User.builder()
                .userFullName("Entity No Default")
                .userEmail("nodefault@example.com")
                .passwordHash("hash")
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build();

        assertThat(user.getUserDob())
                .as("Entity builder must not silently invent a date of birth")
                .isNull();
    }

    @Test
    @DisplayName("PostgreSQL uk_users_active_email expression index enforces uniqueness on case and whitespace variations")
    void activeEmailUniquenessEnforcedOnCaseAndWhitespaceVariations() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String baseEmail = "norm_case_" + suffix + "@example.com";

        User user1 = User.builder()
                .userFullName("First Active User")
                .userDob(LocalDate.of(1994, 3, 20))
                .userEmail("Norm_Case_" + suffix + "@EXAMPLE.com")
                .passwordHash("hash1")
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build();
        userRepository.saveAndFlush(user1);
        registry.registerUser(user1.getUserId());

        // Lowercase variation fails
        User user2 = User.builder()
                .userFullName("Second Active User Case")
                .userDob(LocalDate.of(1992, 4, 15))
                .userEmail(baseEmail.toLowerCase())
                .passwordHash("hash2")
                .userRole(UserRole.HOST)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build();

        assertThatThrownBy(() -> userRepository.saveAndFlush(user2))
                .isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(ex -> assertThat(DatabaseConstraintUtils.isConstraintViolation(ex, "uk_users_active_email")).isTrue());

        // Whitespace variation fails
        User user3 = User.builder()
                .userFullName("Third Active User Whitespace")
                .userDob(LocalDate.of(1991, 7, 10))
                .userEmail("  " + baseEmail + "  ")
                .passwordHash("hash3")
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build();

        assertThatThrownBy(() -> userRepository.saveAndFlush(user3))
                .isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(ex -> assertThat(DatabaseConstraintUtils.isConstraintViolation(ex, "uk_users_active_email")).isTrue());
    }
}
