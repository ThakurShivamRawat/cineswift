package com.cineswift.user;

import com.cineswift.user.internal.schema.UserPreJpaDatabaseMigrator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class UserAuthVersionMigrationIntegrationTest {

    @Autowired
    private UserPreJpaDatabaseMigrator migrator;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("UserPreJpaDatabaseMigrator is idempotent and establishes auth_version column with default 0 and NOT NULL")
    void testMigrationIdempotencyAndColumnConstraints() throws Exception {
        // Run migration again to confirm idempotency
        migrator.afterPropertiesSet();

        // Verify column in PostgreSQL information_schema
        Map<String, Object> colMeta = jdbcTemplate.queryForMap("""
                SELECT column_name, data_type, is_nullable, column_default
                FROM information_schema.columns
                WHERE table_name = 'users' AND column_name = 'auth_version'
                """);

        assertThat(colMeta.get("column_name")).isEqualTo("auth_version");
        assertThat(colMeta.get("data_type")).isEqualTo("integer");
        assertThat(colMeta.get("is_nullable")).isEqualTo("NO");
        assertThat((String) colMeta.get("column_default")).contains("0");

        // Verify no NULL auth_version rows exist
        Integer nullCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users WHERE auth_version IS NULL", Integer.class);
        assertThat(nullCount).isEqualTo(0);
    }
}

