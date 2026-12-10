package com.cineswift.user.internal.schema;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Statement;

@Component("userPreJpaDatabaseMigrator")
@RequiredArgsConstructor
@Slf4j
public class UserPreJpaDatabaseMigrator implements InitializingBean {

    private final DataSource dataSource;

    @Override
    public void afterPropertiesSet() throws Exception {
        log.info("Executing Pre-JPA database migration for user module (auth_version column)...");
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {

            stmt.execute("""
                DO $$
                BEGIN
                    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'users') THEN
                        ALTER TABLE users ADD COLUMN IF NOT EXISTS auth_version INTEGER DEFAULT 0;
                        UPDATE users SET auth_version = 0 WHERE auth_version IS NULL;
                        ALTER TABLE users ALTER COLUMN auth_version SET DEFAULT 0;
                        ALTER TABLE users ALTER COLUMN auth_version SET NOT NULL;
                    END IF;
                END $$;
            """);

            log.info("Pre-JPA database migration for users.auth_version completed successfully.");
        } catch (Exception ex) {
            log.error("Failed to execute Pre-JPA database migration for users.auth_version: {}", ex.getMessage(), ex);
            throw new IllegalStateException("Failed to execute Pre-JPA database migration for users.auth_version", ex);
        }
    }
}

