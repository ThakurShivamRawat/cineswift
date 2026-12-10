package com.cineswift.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProductionSecurityEnvironmentInitializerTest {

    private ProductionSecurityEnvironmentInitializer initializer;
    private MockEnvironment environment;

    @BeforeEach
    void setUp() {
        initializer = new ProductionSecurityEnvironmentInitializer();
        environment = new MockEnvironment();
    }

    private void populateValidProdCredentials(MockEnvironment env) {
        env.setProperty("spring.datasource.username", "cineswift_app");
        env.setProperty("spring.datasource.password", "Sup3rStrongDbPass#2026");
        env.setProperty("cineswift.admin.email", "ops-admin@example-cinema.com");
        env.setProperty("cineswift.admin.password", "ProdAdmin#2026!Secure");
    }

    @Test
    @DisplayName("Non-production profiles allow convenient development and test defaults")
    void nonProdProfiles_allowDefaults() {
        environment.setProperty("spring.datasource.username", "postgres");
        environment.setProperty("spring.datasource.password", "postgres");
        environment.setProperty("cineswift.admin.email", "admin@cineswift.com");
        environment.setProperty("cineswift.admin.password", "AdminSecret123!");

        assertThatCode(() -> initializer.validate(environment)).doesNotThrowAnyException();

        environment.setActiveProfiles("test");
        assertThatCode(() -> initializer.validate(environment)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Valid externally configured production credentials pass startup validation")
    void prodProfile_validCredentials_succeed() {
        environment.setActiveProfiles("prod");
        populateValidProdCredentials(environment);

        assertThatCode(() -> initializer.validate(environment)).doesNotThrowAnyException();

        environment.setActiveProfiles("production");
        assertThatCode(() -> initializer.validate(environment)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Production rejects default or blank database credentials without exposing values")
    void prodProfile_defaultOrMissingDbCredentials_failWithoutSecretLeak() {
        environment.setActiveProfiles("prod");
        populateValidProdCredentials(environment);
        environment.setProperty("spring.datasource.username", "postgres");

        assertThatThrownBy(() -> initializer.validate(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DB_USERNAME");

        populateValidProdCredentials(environment);
        environment.setProperty("spring.datasource.password", "postgres");

        assertThatThrownBy(() -> initializer.validate(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DB_PASSWORD")
                .hasMessageNotContaining("postgres");

        environment.setProperty("spring.datasource.password", "  ");
        assertThatThrownBy(() -> initializer.validate(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DB_PASSWORD");
    }

    @Test
    @DisplayName("Production rejects default or weak administrator bootstrap credentials without exposing values")
    void prodProfile_defaultOrWeakAdminCredentials_failWithoutSecretLeak() {
        environment.setActiveProfiles("production");
        populateValidProdCredentials(environment);
        environment.setProperty("cineswift.admin.email", "admin@cineswift.com");

        assertThatThrownBy(() -> initializer.validate(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("CINESWIFT_ADMIN_EMAIL")
                .hasMessageNotContaining("admin@cineswift.com");

        populateValidProdCredentials(environment);
        environment.setProperty("cineswift.admin.password", "AdminSecret123!");

        assertThatThrownBy(() -> initializer.validate(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("CINESWIFT_ADMIN_PASSWORD")
                .hasMessageNotContaining("AdminSecret123!");

        environment.setProperty("cineswift.admin.password", "TooShort99!");
        assertThatThrownBy(() -> initializer.validate(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("CINESWIFT_ADMIN_PASSWORD")
                .hasMessageNotContaining("TooShort99!");
    }

    @Test
    @DisplayName("Docker profile strictly allows isolated cineswift_docker database")
    void dockerProfile_isolatedDatabase_succeeds() {
        environment.setActiveProfiles("docker");
        environment.setProperty("spring.datasource.url", "jdbc:postgresql://postgres:5432/cineswift_docker");

        assertThatCode(() -> initializer.validate(environment)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Docker profile strictly aborts startup if connecting to host dev or test database")
    void dockerProfile_hostDevOrTestDatabase_abortsStartup() {
        environment.setActiveProfiles("docker");
        environment.setProperty("spring.datasource.url", "jdbc:postgresql://localhost:5432/cineswift");

        assertThatThrownBy(() -> initializer.validate(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("FATAL SAFETY ABORT")
                .hasMessageContaining("cineswift_docker");

        environment.setProperty("spring.datasource.url", "jdbc:postgresql://localhost:5432/cineswift_test");
        assertThatThrownBy(() -> initializer.validate(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("FATAL SAFETY ABORT")
                .hasMessageContaining("cineswift_docker");
    }
}
