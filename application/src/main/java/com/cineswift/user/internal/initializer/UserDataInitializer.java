package com.cineswift.user.internal.initializer;

import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
import com.cineswift.user.internal.model.User;
import com.cineswift.user.internal.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;

@Component
@Slf4j
public class UserDataInitializer implements CommandLineRunner {

    private static final Set<String> PERMITTED_DEMO_PROFILES = Set.of("dev", "local", "test", "default", "docker");

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final String adminEmail;
    private final String adminPassword;
    private final Environment environment;
    private final boolean demoUsersEnabled;

    public UserDataInitializer(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            String adminEmail,
            String adminPassword) {
        this(userRepository, passwordEncoder, adminEmail, adminPassword, null, true);
    }

    @Autowired
    public UserDataInitializer(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            @Value("${cineswift.admin.email}") String adminEmail,
            @Value("${cineswift.admin.password}") String adminPassword,
            Environment environment,
            @Value("${cineswift.demo-users.enabled:true}") boolean demoUsersEnabled) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.adminEmail = adminEmail;
        this.adminPassword = adminPassword;
        this.environment = environment;
        this.demoUsersEnabled = demoUsersEnabled;
    }

    @Override
    public void run(String... args) {
        seedAdminIfNotExists();
        if (shouldSeedDemoUsers()) {
            seedUserIfNotExists("demo@cineswift.com", "Demo Customer", "ChangeMe123!", UserRole.CUSTOMER, UserAccountStatus.ACTIVE);
            seedUserIfNotExists("disabled@cineswift.com", "Disabled User", "ChangeMe123!", UserRole.CUSTOMER, UserAccountStatus.DISABLED);
            seedUserIfNotExists("suspended@cineswift.com", "Suspended User", "ChangeMe123!", UserRole.CUSTOMER, UserAccountStatus.SUSPENDED);
        } else {
            log.info("Skipping demo user seeding for current profile configuration.");
        }
    }

    private boolean shouldSeedDemoUsers() {
        if (!demoUsersEnabled) {
            return false;
        }
        if (environment == null) {
            return true;
        }
        String[] activeProfiles = environment.getActiveProfiles();
        boolean isProd = Arrays.stream(activeProfiles)
                .anyMatch(p -> p.equalsIgnoreCase("prod") || p.equalsIgnoreCase("production"));
        if (isProd) {
            return false;
        }
        return activeProfiles.length == 0
                || Arrays.stream(activeProfiles).anyMatch(p -> PERMITTED_DEMO_PROFILES.contains(p.toLowerCase(Locale.ROOT)));
    }

    private void seedAdminIfNotExists() {
        String normalizedEmail = adminEmail.trim().toLowerCase(Locale.ROOT);
        var existingUserOpt = userRepository.findByUserEmail(normalizedEmail);
        if (existingUserOpt.isPresent()) {
            User existingUser = existingUserOpt.get();
            if (existingUser.getUserRole() == UserRole.ADMIN) {
                log.info("Admin account already exists with role ADMIN: {}", normalizedEmail);
                return;
            }
            String errorMsg = String.format(
                    "Configured admin email '%s' already exists with non-ADMIN role '%s'. Startup aborted.",
                    normalizedEmail, existingUser.getUserRole());
            log.error(errorMsg);
            throw new IllegalStateException(errorMsg);
        }

        User admin = User.builder()
                .userFullName("CineSwift Admin")
                .userDob(LocalDate.of(1990, 1, 1))
                .userEmail(normalizedEmail)
                .passwordHash(passwordEncoder.encode(adminPassword))
                .userPhoneNumber("+1000000000")
                .userRole(UserRole.ADMIN)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build();

        userRepository.save(admin);
        log.info("Initialized default admin user: {}", normalizedEmail);
    }

    private void seedUserIfNotExists(String email, String fullName, String password, UserRole role, UserAccountStatus status) {
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        if (!userRepository.existsByUserEmail(normalizedEmail)) {
            User user = User.builder()
                    .userFullName(fullName)
                    .userDob(LocalDate.of(1995, 1, 1))
                    .userEmail(normalizedEmail)
                    .passwordHash(passwordEncoder.encode(password))
                    .userPhoneNumber("+1234567890")
                    .userRole(role)
                    .userAccountStatus(status)
                    .build();

            userRepository.save(user);
            log.info("Initialized development test user: {} with status {}", normalizedEmail, status);
        }
    }
}
