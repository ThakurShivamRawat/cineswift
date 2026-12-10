package com.cineswift.show.internal.schema;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Statement;

@Component("showPreJpaDatabaseMigrator")
@RequiredArgsConstructor
@Slf4j
public class ShowPreJpaDatabaseMigrator implements InitializingBean {

    private final DataSource dataSource;

    @Override
    public void afterPropertiesSet() throws Exception {
        log.info("Executing Pre-JPA database migration for show module (cancellation_reason column)...");
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {

            stmt.execute("""
                DO $$
                BEGIN
                    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'shows') THEN
                        ALTER TABLE shows ADD COLUMN IF NOT EXISTS cancellation_reason VARCHAR(500);
                    END IF;
                END $$;
            """);

            log.info("Pre-JPA database migration for shows.cancellation_reason completed successfully.");
        } catch (Exception ex) {
            log.error("Failed Pre-JPA migration for shows.cancellation_reason: {}", ex.getMessage(), ex);
            throw new IllegalStateException("Failed Pre-JPA migration for shows.cancellation_reason", ex);
        }
    }
}
