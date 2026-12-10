package com.cineswift.test.guard;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.Banner;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationListener;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.beans.factory.annotation.Autowired;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TestDatabaseSafetyGuardTest {

    @Nested
    @DisplayName("Environment Initializer Unit Tests")
    class EnvironmentInitializerTests {

        private final TestDatabaseSafetyEnvironmentInitializer initializer = new TestDatabaseSafetyEnvironmentInitializer();

        @Test
        @DisplayName("Accepts spring.datasource.url pointing to cineswift_test")
        void acceptsCineswiftTestDatabase() {
            GenericApplicationContext context = new GenericApplicationContext();
            context.getEnvironment().getPropertySources().addFirst(
                    new MapPropertySource("testProps", Map.of(
                            "spring.datasource.url", "jdbc:postgresql://localhost:5432/cineswift_test"
                    ))
            );

            assertThatCode(() -> initializer.initialize(context))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("Rejects spring.datasource.url pointing to development database cineswift")
        void rejectsDevelopmentDatabase() {
            GenericApplicationContext context = new GenericApplicationContext();
            context.getEnvironment().getPropertySources().addFirst(
                    new MapPropertySource("testProps", Map.of(
                            "spring.datasource.url", "jdbc:postgresql://localhost:5432/cineswift"
                    ))
            );

            assertThatThrownBy(() -> initializer.initialize(context))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("FATAL SAFETY ABORT")
                    .hasMessageContaining("forbidden database 'cineswift'")
                    .hasMessageContaining("Only the dedicated test database 'cineswift_test' is permitted");
        }

        @Test
        @DisplayName("Rejects spring.datasource.url pointing to unknown database name")
        void rejectsUnknownDatabase() {
            GenericApplicationContext context = new GenericApplicationContext();
            context.getEnvironment().getPropertySources().addFirst(
                    new MapPropertySource("testProps", Map.of(
                            "spring.datasource.url", "jdbc:postgresql://localhost:5432/unknown_production_db"
                    ))
            );

            assertThatThrownBy(() -> initializer.initialize(context))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("forbidden database 'unknown_production_db'");
        }

        @Test
        @DisplayName("Rejects missing spring.datasource.url")
        void rejectsMissingDatasourceUrl() {
            GenericApplicationContext context = new GenericApplicationContext();

            assertThatThrownBy(() -> initializer.initialize(context))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("spring.datasource.url is missing in test context");
        }

        @Test
        @DisplayName("Sanitizes password in JDBC URL when reporting errors")
        void sanitizesPasswordInJdbcUrl() {
            String rawUrl = "jdbc:postgresql://localhost:5432/cineswift?user=admin&password=SecretPassword123!";
            String sanitized = TestDatabaseSafetyEnvironmentInitializer.sanitizeJdbcUrl(rawUrl);

            assertThat(sanitized).doesNotContain("SecretPassword123!");
            assertThat(sanitized).contains("password=[REDACTED]");
        }
    }

    @Nested
    @DisplayName("Physical DataSource BeanPostProcessor Unit Tests")
    class DataSourcePostProcessorTests {

        private final TestDatabaseSafetyGuard guard = new TestDatabaseSafetyGuard();

        @Test
        @DisplayName("Accepts DataSource when connection catalog is cineswift_test")
        void acceptsPermittedCatalog() throws SQLException {
            DataSource mockDs = mock(DataSource.class);
            Connection mockConn = mock(Connection.class);
            when(mockDs.getConnection()).thenReturn(mockConn);
            when(mockConn.getCatalog()).thenReturn("cineswift_test");

            assertThatCode(() -> guard.validatePhysicalDataSource(mockDs, "dataSource"))
                    .doesNotThrowAnyException();

            verify(mockConn).close();
        }

        @Test
        @DisplayName("Rejects DataSource when connection catalog is development database cineswift")
        void rejectsDevelopmentCatalog() throws SQLException {
            DataSource mockDs = mock(DataSource.class);
            Connection mockConn = mock(Connection.class);
            when(mockDs.getConnection()).thenReturn(mockConn);
            when(mockConn.getCatalog()).thenReturn("cineswift");

            assertThatThrownBy(() -> guard.validatePhysicalDataSource(mockDs, "dataSource"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("FATAL SAFETY ABORT")
                    .hasMessageContaining("forbidden database 'cineswift'")
                    .hasMessageContaining("must strictly and exclusively connect to 'cineswift_test'");

            verify(mockConn).close();
        }

        @Test
        @DisplayName("Rejects DataSource when connection catalog is null or unknown")
        void rejectsUnknownCatalog() throws SQLException {
            DataSource mockDs = mock(DataSource.class);
            Connection mockConn = mock(Connection.class);
            when(mockDs.getConnection()).thenReturn(mockConn);
            when(mockConn.getCatalog()).thenReturn("postgres");

            assertThatThrownBy(() -> guard.validatePhysicalDataSource(mockDs, "dataSource"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("forbidden database 'postgres'");

            verify(mockConn).close();
        }

        @Test
        @DisplayName("Rejects DataSource when getConnection throws SQLException")
        void rejectsOnSqlException() throws SQLException {
            DataSource mockDs = mock(DataSource.class);
            when(mockDs.getConnection()).thenThrow(new SQLException("Connection refused"));

            assertThatThrownBy(() -> guard.validatePhysicalDataSource(mockDs, "dataSource"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Failed to verify physical database identity");
        }
    }

    @Nested
    @SpringBootTest
    @DisplayName("Spring Boot Integration Test with Real Test Database")
    class SpringContextIntegrationVerification {

        @Autowired
        private DataSource dataSource;

        @Test
        @DisplayName("Spring context successfully boots against cineswift_test catalog")
        void contextBootsAgainstPermittedDatabase() throws SQLException {
            assertThat(dataSource).isNotNull();
            try (Connection conn = dataSource.getConnection()) {
                assertThat(conn.getCatalog()).isEqualToIgnoringCase("cineswift_test");
            }
        }
    }

    @Nested
    @DisplayName("End-to-End Startup Safety Rejection Tests")
    class EndToEndStartupSafetyRejectionTests {

        @Test
        @DisplayName("Application startup aborts immediately when configured with forbidden database cineswift")
        void startupAbortsWhenConfiguredWithDevelopmentDatabase() {
            AtomicBoolean contextRefreshed = new AtomicBoolean(false);

            assertThatThrownBy(() -> {
                new SpringApplicationBuilder(com.cineswift.Application.class)
                        .bannerMode(Banner.Mode.OFF)
                        .listeners((ApplicationListener<ContextRefreshedEvent>) event -> contextRefreshed.set(true))
                        .run(
                                "--spring.datasource.url=jdbc:postgresql://localhost:5432/cineswift",
                                "--spring.profiles.active=test"
                        );
            })
            .isInstanceOf(Exception.class)
            .satisfies(ex -> {
                Throwable root = ex;
                while (root.getCause() != null && root.getCause() != root) {
                    root = root.getCause();
                }
                assertThat(root)
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("FATAL SAFETY ABORT")
                        .hasMessageContaining("forbidden database 'cineswift'")
                        .hasMessageContaining("Only the dedicated test database 'cineswift_test' is permitted");

                // Verify the fatal abort originated from TestDatabaseSafetyEnvironmentInitializer.initialize
                assertThat(root.getStackTrace())
                        .anyMatch(el -> el.getClassName().equals(TestDatabaseSafetyEnvironmentInitializer.class.getName())
                                && el.getMethodName().equals("initialize"));
            });

            // Context was aborted during prepareContext() before any bean or connection was initialized
            assertThat(contextRefreshed.get())
                    .as("Context refresh must NEVER occur when configured with forbidden database")
                    .isFalse();
        }

        @Test
        @DisplayName("Application startup aborts immediately when configured with arbitrary unapproved database")
        void startupAbortsWhenConfiguredWithArbitraryDatabase() {
            AtomicBoolean contextRefreshed = new AtomicBoolean(false);

            assertThatThrownBy(() -> {
                new SpringApplicationBuilder(com.cineswift.Application.class)
                        .bannerMode(Banner.Mode.OFF)
                        .listeners((ApplicationListener<ContextRefreshedEvent>) event -> contextRefreshed.set(true))
                        .run(
                                "--spring.datasource.url=jdbc:postgresql://localhost:5432/production_cineswift",
                                "--spring.profiles.active=test"
                        );
            })
            .isInstanceOf(Exception.class)
            .satisfies(ex -> {
                Throwable root = ex;
                while (root.getCause() != null && root.getCause() != root) {
                    root = root.getCause();
                }
                assertThat(root)
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("FATAL SAFETY ABORT")
                        .hasMessageContaining("forbidden database 'production_cineswift'");
            });

            assertThat(contextRefreshed.get()).isFalse();
        }
    }
}

