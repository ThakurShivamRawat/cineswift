package com.cineswift.user;

import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
import com.cineswift.user.internal.initializer.UserDataInitializer;
import com.cineswift.user.internal.model.User;
import com.cineswift.user.internal.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserDataInitializerTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    private UserDataInitializer initializer;

    @BeforeEach
    void setUp() {
        initializer = new UserDataInitializer(userRepository, passwordEncoder, "admin@cineswift.com", "AdminPass123!");
    }

    @Test
    @DisplayName("Seeds admin and demo accounts when they do not exist")
    void seedsAdminWhenNotExists() {
        when(userRepository.findByUserEmail("admin@cineswift.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode(any())).thenReturn("encodedPass");

        initializer.run();

        org.mockito.ArgumentCaptor<User> captor = org.mockito.ArgumentCaptor.forClass(User.class);
        verify(userRepository, org.mockito.Mockito.times(4)).save(captor.capture());

        assertThat(captor.getAllValues())
                .extracting(User::getUserEmail)
                .contains("admin@cineswift.com", "demo@cineswift.com", "disabled@cineswift.com", "suspended@cineswift.com");

        User admin = captor.getAllValues().stream()
                .filter(u -> u.getUserEmail().equals("admin@cineswift.com"))
                .findFirst().orElseThrow();
        assertThat(admin.getUserRole()).isEqualTo(UserRole.ADMIN);
    }

    @Test
    @DisplayName("Skips admin seeding idempotently when admin account already exists")
    void skipsAdminWhenAlreadyExists() {
        User existingAdmin = User.builder()
                .userId(1L)
                .userFullName("Admin User")
                .userDob(LocalDate.of(1990, 1, 1))
                .userEmail("admin@cineswift.com")
                .userRole(UserRole.ADMIN)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build();

        when(userRepository.findByUserEmail("admin@cineswift.com")).thenReturn(Optional.of(existingAdmin));

        initializer.run();

        verify(passwordEncoder, never()).encode("AdminPass123!");
    }

    @Test
    @DisplayName("Throws IllegalStateException when admin email exists with non-ADMIN role")
    void throwsWhenAdminEmailHasWrongRole() {
        User conflictingUser = User.builder()
                .userId(2L)
                .userFullName("Conflicting User")
                .userDob(LocalDate.of(1995, 5, 20))
                .userEmail("admin@cineswift.com")
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build();

        when(userRepository.findByUserEmail("admin@cineswift.com")).thenReturn(Optional.of(conflictingUser));

        assertThatThrownBy(() -> initializer.run())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("already exists with non-ADMIN role");
    }

    @Test
    @DisplayName("Production profile seeds configured ADMIN only and skips demo customer accounts")
    void prodProfile_seedsAdminOnlyWithoutDemoAccounts() {
        org.springframework.mock.env.MockEnvironment env = new org.springframework.mock.env.MockEnvironment();
        env.setActiveProfiles("prod");

        UserDataInitializer prodInitializer = new UserDataInitializer(
                userRepository, passwordEncoder, "ops-admin@example-cinema.com", "ProdAdmin#2026!Secure", env, true);

        when(userRepository.findByUserEmail("ops-admin@example-cinema.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("ProdAdmin#2026!Secure")).thenReturn("encodedAdmin");

        prodInitializer.run();

        org.mockito.ArgumentCaptor<User> captor = org.mockito.ArgumentCaptor.forClass(User.class);
        verify(userRepository, org.mockito.Mockito.times(1)).save(captor.capture());
        assertThat(captor.getValue().getUserEmail()).isEqualTo("ops-admin@example-cinema.com");
        assertThat(captor.getValue().getUserRole()).isEqualTo(UserRole.ADMIN);
    }

    @Test
    @DisplayName("Unrecognized non-dev profile (e.g. staging) skips demo customer accounts")
    void stagingProfile_skipsDemoAccounts() {
        org.springframework.mock.env.MockEnvironment env = new org.springframework.mock.env.MockEnvironment();
        env.setActiveProfiles("staging");

        UserDataInitializer stagingInitializer = new UserDataInitializer(
                userRepository, passwordEncoder, "staging-admin@example.com", "StagingAdmin#2026", env, true);

        when(userRepository.findByUserEmail("staging-admin@example.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("StagingAdmin#2026")).thenReturn("encodedStagingAdmin");

        stagingInitializer.run();

        verify(userRepository, org.mockito.Mockito.times(1)).save(any(User.class));
        verify(userRepository, never()).existsByUserEmail("demo@cineswift.com");
    }

    @Test
    @DisplayName("Test profile seeds demo customer accounts only when missing and respects disable flag")
    void testProfile_seedsMissingDemoUsersUnlessDisabled() {
        org.springframework.mock.env.MockEnvironment testEnv = new org.springframework.mock.env.MockEnvironment();
        testEnv.setActiveProfiles("test");

        UserDataInitializer testInitializer = new UserDataInitializer(
                userRepository, passwordEncoder, "admin@cineswift.com", "AdminSecret123!", testEnv, true);

        when(userRepository.findByUserEmail("admin@cineswift.com")).thenReturn(Optional.empty());
        when(userRepository.existsByUserEmail("demo@cineswift.com")).thenReturn(true);
        when(userRepository.existsByUserEmail("disabled@cineswift.com")).thenReturn(false);
        when(userRepository.existsByUserEmail("suspended@cineswift.com")).thenReturn(false);
        when(passwordEncoder.encode(any())).thenReturn("encoded");

        testInitializer.run();

        org.mockito.ArgumentCaptor<User> captor = org.mockito.ArgumentCaptor.forClass(User.class);
        verify(userRepository, org.mockito.Mockito.times(3)).save(captor.capture());
        assertThat(captor.getAllValues())
                .extracting(User::getUserEmail)
                .containsExactly("admin@cineswift.com", "disabled@cineswift.com", "suspended@cineswift.com");

        UserRepository disabledFlagRepo = org.mockito.Mockito.mock(UserRepository.class);
        UserDataInitializer disabledDemoInitializer = new UserDataInitializer(
                disabledFlagRepo, passwordEncoder, "admin@cineswift.com", "AdminSecret123!", testEnv, false);
        when(disabledFlagRepo.findByUserEmail("admin@cineswift.com")).thenReturn(Optional.empty());

        disabledDemoInitializer.run();
        verify(disabledFlagRepo, org.mockito.Mockito.times(1)).save(any(User.class));
    }
}
