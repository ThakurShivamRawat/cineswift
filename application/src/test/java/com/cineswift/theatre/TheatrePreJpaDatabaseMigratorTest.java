package com.cineswift.theatre;

import com.cineswift.theatre.internal.schema.TheatrePreJpaDatabaseMigrator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.stubbing.OngoingStubbing;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("TheatrePreJpaDatabaseMigrator Schema State Classification Tests")
class TheatrePreJpaDatabaseMigratorTest {

    private DataSource dataSource;
    private Connection connection;
    private Statement statement;
    private TheatrePreJpaDatabaseMigrator migrator;

    @BeforeEach
    void setUp() throws SQLException {
        dataSource = mock(DataSource.class);
        connection = mock(Connection.class);
        statement = mock(Statement.class);

        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.createStatement()).thenReturn(statement);

        migrator = new TheatrePreJpaDatabaseMigrator(dataSource);
    }

    private void mockInformationSchemaTables(List<String> existingTables) throws SQLException {
        ResultSet rs = mock(ResultSet.class);
        when(statement.executeQuery(contains("information_schema.tables"))).thenReturn(rs);

        if (existingTables.isEmpty()) {
            when(rs.next()).thenReturn(false);
        } else {
            Boolean[] nextReturns = new Boolean[existingTables.size() + 1];
            for (int i = 0; i < existingTables.size(); i++) {
                nextReturns[i] = true;
            }
            nextReturns[existingTables.size()] = false;

            when(rs.next()).thenReturn(nextReturns[0], java.util.Arrays.copyOfRange(nextReturns, 1, nextReturns.length));

            OngoingStubbing<String> getStringStub = when(rs.getString("table_name"));
            for (String tableName : existingTables) {
                getStringStub = getStringStub.thenReturn(tableName);
            }
        }
    }

    @Nested
    @DisplayName("Case A: Fresh Database")
    class CaseAFreshDatabaseTests {

        @Test
        @DisplayName("Case A: Fresh database skips Pre-JPA migration cleanly without executing DDL")
        void freshDatabaseSkipsMigration() throws Exception {
            mockInformationSchemaTables(List.of());

            assertThatCode(() -> migrator.afterPropertiesSet())
                    .doesNotThrowAnyException();

            // Statement.executeQuery was called to inspect information_schema.tables
            verify(statement, times(1)).executeQuery(contains("information_schema.tables"));
            // But execute() was NEVER called because migration was cleanly skipped
            verify(statement, never()).execute(anyString());
        }
    }

    @Nested
    @DisplayName("Case B: Fully Initialized Existing Database")
    class CaseBExistingDatabaseTests {

        @Test
        @DisplayName("Case B: Existing database with all 4 tables executes Pre-JPA migration statements")
        void fullyInitializedDatabaseExecutesMigration() throws Exception {
            mockInformationSchemaTables(List.of("theatres", "auditoriums", "sections", "seats"));

            // Mock collision check queries to return empty result sets (no collisions)
            ResultSet emptyCollisionRs = mock(ResultSet.class);
            when(emptyCollisionRs.next()).thenReturn(false);

            when(statement.executeQuery(contains("GROUP BY auditorium_id, UPPER(TRIM(section_name))"))).thenReturn(emptyCollisionRs);
            when(statement.executeQuery(contains("GROUP BY auditorium_id, grid_row, grid_col"))).thenReturn(emptyCollisionRs);
            when(statement.executeQuery(contains("GROUP BY section_id, btrim(row_name), seat_position"))).thenReturn(emptyCollisionRs);

            // Mock orphaned seats check to return count = 0
            ResultSet orphanCountRs = mock(ResultSet.class);
            when(orphanCountRs.next()).thenReturn(true, false);
            when(orphanCountRs.getLong("cnt")).thenReturn(0L);
            when(statement.executeQuery(contains("SELECT COUNT(*) AS cnt FROM seats WHERE auditorium_id IS NULL"))).thenReturn(orphanCountRs);

            assertThatCode(() -> migrator.afterPropertiesSet())
                    .doesNotThrowAnyException();

            verify(statement).executeQuery(contains("information_schema.tables"));
            // Verify migration statements (ALTER TABLE, UPDATE, Triggers) were executed
            verify(statement, atLeastOnce()).execute(contains("ALTER TABLE auditoriums ADD COLUMN IF NOT EXISTS auditorium_status"));
            verify(statement, atLeastOnce()).execute(contains("ALTER TABLE sections ADD COLUMN IF NOT EXISTS section_status"));
            verify(statement, atLeastOnce()).execute(contains("ALTER TABLE seats ADD COLUMN IF NOT EXISTS seat_status"));
            verify(statement, atLeastOnce()).execute(contains("UPDATE auditoriums a"));
            verify(statement, atLeastOnce()).execute(contains("UPDATE sections s"));
            verify(statement, atLeastOnce()).execute(contains("UPDATE seats st"));
        }
    }

    @Nested
    @DisplayName("Case C: Partially Initialized / Inconsistent Database")
    class CaseCPartiallyInitializedDatabaseTests {

        @Test
        @DisplayName("Case C1: Only theatres table exists throws IllegalStateException detailing missing tables")
        void onlyTheatresExistsThrowsException() throws SQLException {
            mockInformationSchemaTables(List.of("theatres"));

            assertThatThrownBy(() -> migrator.afterPropertiesSet())
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Database migration aborted: Inconsistent/partially initialized theatre schema detected!")
                    .hasMessageContaining("Found tables: [theatres]")
                    .hasMessageContaining("missing required tables: [auditoriums, seats, sections]");

            // Verify no migration DDL was executed
            verify(statement, never()).execute(anyString());
        }

        @Test
        @DisplayName("Case C2: Only theatres and auditoriums tables exist throws IllegalStateException")
        void theatresAndAuditoriumsExistThrowsException() throws SQLException {
            mockInformationSchemaTables(List.of("theatres", "auditoriums"));

            assertThatThrownBy(() -> migrator.afterPropertiesSet())
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Database migration aborted: Inconsistent/partially initialized theatre schema detected!")
                    .hasMessageContaining("Found tables: [auditoriums, theatres]")
                    .hasMessageContaining("missing required tables: [seats, sections]");

            verify(statement, never()).execute(anyString());
        }

        @Test
        @DisplayName("Case C3: 3 tables exist with seats missing throws IllegalStateException")
        void missingSeatsOnlyThrowsException() throws SQLException {
            mockInformationSchemaTables(List.of("theatres", "auditoriums", "sections"));

            assertThatThrownBy(() -> migrator.afterPropertiesSet())
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Database migration aborted: Inconsistent/partially initialized theatre schema detected!")
                    .hasMessageContaining("Found tables: [auditoriums, sections, theatres]")
                    .hasMessageContaining("missing required tables: [seats]");

            verify(statement, never()).execute(anyString());
        }
    }
}
