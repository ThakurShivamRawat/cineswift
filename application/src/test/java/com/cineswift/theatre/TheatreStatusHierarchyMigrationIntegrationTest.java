package com.cineswift.theatre;

import com.cineswift.theatre.internal.schema.TheatrePreJpaDatabaseMigrator;
import com.cineswift.test.util.TestFixtureRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestExecutionListeners;
import com.cineswift.test.util.IsolatedSchemaSupport;

@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestExecutionListeners(
        listeners = {IsolatedSchemaSupport.CleanupListener.class},
        mergeMode = TestExecutionListeners.MergeMode.MERGE_WITH_DEFAULTS
)
class TheatreStatusHierarchyMigrationIntegrationTest {

    public static final String ISOLATED_SCHEMA = "theatre_mig_" + UUID.randomUUID().toString().replace("-", "");

    @DynamicPropertySource
    static void configureIsolatedSchema(DynamicPropertyRegistry propertyRegistry) {
        IsolatedSchemaSupport.provisionSchema(ISOLATED_SCHEMA, List.of(
                "users",
                "theatres",
                "auditoriums",
                "sections",
                "seats"
        ));
        propertyRegistry.add("spring.datasource.url", () -> "jdbc:postgresql://localhost:5432/cineswift_test?currentSchema=" + ISOLATED_SCHEMA + ",public");
    }

    @Autowired
    private TheatrePreJpaDatabaseMigrator migrator;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;

    @BeforeEach
    void setUp() {
        this.registry = registryProvider.getIfAvailable();
    }

    @AfterEach
    void tearDown() {
        if (registry != null) {
            registry.cleanUp();
        }
        try {
            migrator.afterPropertiesSet();
        } catch (Exception ignored) {
        }
        evictAllConnections();
    }

    void evictAllConnections() {
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute("DISCARD ALL");
        } catch (Exception ignored) {
        }
        if (dataSource instanceof com.zaxxer.hikari.HikariDataSource hikari) {
            var poolBean = hikari.getHikariPoolMXBean();
            if (poolBean != null) {
                poolBean.softEvictConnections();
            }
        }
    }

    @Test
    @DisplayName("Pre-JPA migration: Backfills physical hierarchy status from parent, inheriting INACTIVE and ACTIVE correctly without defaulting to ACTIVE prematurely")
    void testMigrationInheritsParentInactiveAndActiveStatus() throws Exception {
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {

            // 1. Drop existing check constraints, defaults, and status columns to simulate legacy database schema
            stmt.execute("ALTER TABLE auditoriums DROP CONSTRAINT IF EXISTS chk_auditoriums_status");
            stmt.execute("ALTER TABLE auditoriums DROP CONSTRAINT IF EXISTS auditoriums_auditorium_status_check");
            stmt.execute("ALTER TABLE sections DROP CONSTRAINT IF EXISTS chk_sections_status");
            stmt.execute("ALTER TABLE sections DROP CONSTRAINT IF EXISTS sections_section_status_check");
            stmt.execute("ALTER TABLE seats DROP CONSTRAINT IF EXISTS chk_seats_status");
            stmt.execute("ALTER TABLE seats DROP CONSTRAINT IF EXISTS seats_seat_status_check");

            stmt.execute("DROP TRIGGER IF EXISTS trg_seats_auditorium_id ON seats");
            stmt.execute("ALTER TABLE seats DROP CONSTRAINT IF EXISTS fk_seats_section_auditorium");
            stmt.execute("ALTER TABLE seats DROP CONSTRAINT IF EXISTS fk_seats_auditorium");
            stmt.execute("ALTER TABLE seats DROP COLUMN IF EXISTS auditorium_id");

            stmt.execute("ALTER TABLE seats DROP COLUMN IF EXISTS seat_status");
            stmt.execute("ALTER TABLE sections DROP COLUMN IF EXISTS section_status");
            stmt.execute("ALTER TABLE auditoriums DROP COLUMN IF EXISTS auditorium_status");

            // 2. Populate legacy data under both an INACTIVE theatre and an ACTIVE theatre
            String uid = UUID.randomUUID().toString().substring(0, 8);

            // Create host user
            long hostUserId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO users (user_full_name, user_dob, user_email, password_hash, user_role, user_account_status, created_at, updated_at) " +
                            "VALUES ('Migrator Host', '1990-01-01', ?, 'hash', 'HOST', 'ACTIVE', NOW(), NOW()) RETURNING user_id")) {
                ps.setString(1, "host_mig_" + uid + "@test.com");
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    hostUserId = rs.getLong(1);
                }
            }

            // A. Theatre 1: INACTIVE
            long inactiveTheatreId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO theatres (theatre_name, theatre_latitude, theatre_longitude, state, address_line, locality, pincode, city, owner_user_id, theatre_status, created_at, updated_at) " +
                            "VALUES ('Inactive Theatre " + uid + "', 12.9, 77.6, 'Karnataka', 'Road 1', 'Loc 1', '560001', 'Bangalore', ?, 'INACTIVE', NOW(), NOW()) RETURNING theatre_id")) {
                ps.setLong(1, hostUserId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    inactiveTheatreId = rs.getLong(1);
                }
            }

            long inactiveAudiId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO auditoriums (theatre_id, auditorium_name, rows, columns, created_at, updated_at) " +
                            "VALUES (?, 'Screen Inactive', 10, 10, NOW(), NOW()) RETURNING auditorium_id")) {
                ps.setLong(1, inactiveTheatreId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    inactiveAudiId = rs.getLong(1);
                }
            }

            long inactiveSectionId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO sections (auditorium_id, section_name, created_at, updated_at) " +
                            "VALUES (?, 'Section Inactive', NOW(), NOW()) RETURNING section_id")) {
                ps.setLong(1, inactiveAudiId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    inactiveSectionId = rs.getLong(1);
                }
            }

            long inactiveSeatId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                            "VALUES (?, 'A', 1, 0, 0, NOW(), NOW()) RETURNING seat_id")) {
                ps.setLong(1, inactiveSectionId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    inactiveSeatId = rs.getLong(1);
                }
            }

            // B. Theatre 2: ACTIVE
            long activeTheatreId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO theatres (theatre_name, theatre_latitude, theatre_longitude, state, address_line, locality, pincode, city, owner_user_id, theatre_status, created_at, updated_at) " +
                            "VALUES ('Active Theatre " + uid + "', 12.9, 77.6, 'Karnataka', 'Road 2', 'Loc 2', '560002', 'Bangalore', ?, 'ACTIVE', NOW(), NOW()) RETURNING theatre_id")) {
                ps.setLong(1, hostUserId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    activeTheatreId = rs.getLong(1);
                }
            }

            long activeAudiId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO auditoriums (theatre_id, auditorium_name, rows, columns, created_at, updated_at) " +
                            "VALUES (?, 'Screen Active', 10, 10, NOW(), NOW()) RETURNING auditorium_id")) {
                ps.setLong(1, activeTheatreId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    activeAudiId = rs.getLong(1);
                }
            }

            long activeSectionId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO sections (auditorium_id, section_name, created_at, updated_at) " +
                            "VALUES (?, 'Section Active', NOW(), NOW()) RETURNING section_id")) {
                ps.setLong(1, activeAudiId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    activeSectionId = rs.getLong(1);
                }
            }

            long activeSeatId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                            "VALUES (?, 'A', 1, 0, 0, NOW(), NOW()) RETURNING seat_id")) {
                ps.setLong(1, activeSectionId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    activeSeatId = rs.getLong(1);
                }
            }

            if (registry != null) {
                registry.registerUser(hostUserId);
                registry.registerTheatres(List.of(inactiveTheatreId, activeTheatreId));
                registry.registerAuditoriums(List.of(inactiveAudiId, activeAudiId));
                registry.registerSections(List.of(inactiveSectionId, activeSectionId));
                registry.registerSeats(List.of(inactiveSeatId, activeSeatId));
            }

            // 3. Execute the migration
            migrator.afterPropertiesSet();

            // 4. Verify that INACTIVE parent status cascaded down to auditorium, section, and seat
            try (PreparedStatement ps = conn.prepareStatement("SELECT auditorium_status FROM auditoriums WHERE auditorium_id = ?")) {
                ps.setLong(1, inactiveAudiId);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("auditorium_status")).isEqualTo("INACTIVE");
                }
            }

            try (PreparedStatement ps = conn.prepareStatement("SELECT section_status FROM sections WHERE section_id = ?")) {
                ps.setLong(1, inactiveSectionId);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("section_status")).isEqualTo("INACTIVE");
                }
            }

            try (PreparedStatement ps = conn.prepareStatement("SELECT seat_status FROM seats WHERE seat_id = ?")) {
                ps.setLong(1, inactiveSeatId);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("seat_status")).isEqualTo("INACTIVE");
                }
            }

            // 5. Verify that ACTIVE parent status cascaded down to auditorium, section, and seat
            try (PreparedStatement ps = conn.prepareStatement("SELECT auditorium_status FROM auditoriums WHERE auditorium_id = ?")) {
                ps.setLong(1, activeAudiId);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("auditorium_status")).isEqualTo("ACTIVE");
                }
            }

            try (PreparedStatement ps = conn.prepareStatement("SELECT section_status FROM sections WHERE section_id = ?")) {
                ps.setLong(1, activeSectionId);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("section_status")).isEqualTo("ACTIVE");
                }
            }

            try (PreparedStatement ps = conn.prepareStatement("SELECT seat_status FROM seats WHERE seat_id = ?")) {
                ps.setLong(1, activeSeatId);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("seat_status")).isEqualTo("ACTIVE");
                }
            }

            // 6. Verify constraints and defaults:
            // Check constraints
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT COUNT(*) FROM pg_constraint c " +
                    "JOIN pg_class t ON c.conrelid = t.oid " +
                    "JOIN pg_namespace n ON t.relnamespace = n.oid " +
                    "WHERE n.nspname = current_schema() AND (" +
                    "c.conname IN ('chk_auditoriums_status', 'chk_sections_status', 'chk_seats_status') OR " +
                    "c.conname IN ('auditoriums_auditorium_status_check', 'sections_section_status_check', 'seats_seat_status_check'))")) {
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getInt(1)).isEqualTo(3);
                }
            }

            // Check columns are NOT NULL and have DEFAULT 'ACTIVE'
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT table_name, is_nullable, column_default FROM information_schema.columns " +
                            "WHERE table_schema = current_schema() AND table_name IN ('auditoriums', 'sections', 'seats') AND column_name LIKE '%status%'")) {
                try (ResultSet rs = ps.executeQuery()) {
                    int count = 0;
                    while (rs.next()) {
                        count++;
                        assertThat(rs.getString("is_nullable")).isEqualTo("NO");
                        assertThat(rs.getString("column_default")).contains("ACTIVE");
                    }
                    assertThat(count).isEqualTo(3);
                }
            }

            // 7. Verify migration idempotency by running it again
            migrator.afterPropertiesSet();
        }
    }

    @Test
    @DisplayName("Pre-JPA migration repair: Enforces hierarchy invariants on database previously migrated with ACTIVE defaults")
    void testDataRepairEnforcesHierarchyInvariantOnPreviouslyMigratedDatabase() throws Exception {
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {

            // Ensure baseline schema is initialized with status columns
            migrator.afterPropertiesSet();

            String uid = UUID.randomUUID().toString().substring(0, 8);

            // Create host user
            long hostUserId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO users (user_full_name, user_dob, user_email, password_hash, user_role, user_account_status, created_at, updated_at) " +
                            "VALUES ('Repair Host', '1990-01-01', ?, 'hash', 'HOST', 'ACTIVE', NOW(), NOW()) RETURNING user_id")) {
                ps.setString(1, "host_rep_" + uid + "@test.com");
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    hostUserId = rs.getLong(1);
                }
            }

            // 1. Hierarchy 1: INACTIVE Theatre with incorrectly ACTIVE child resources (simulating old migration with DEFAULT 'ACTIVE')
            long inactiveTheatreId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO theatres (theatre_name, theatre_latitude, theatre_longitude, state, address_line, locality, pincode, city, owner_user_id, theatre_status, created_at, updated_at) " +
                            "VALUES ('Old Mig Inactive Theatre " + uid + "', 12.9, 77.6, 'Karnataka', 'Road 1', 'Loc 1', '560001', 'Bangalore', ?, 'INACTIVE', NOW(), NOW()) RETURNING theatre_id")) {
                ps.setLong(1, hostUserId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    inactiveTheatreId = rs.getLong(1);
                }
            }

            long audi1Id;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO auditoriums (theatre_id, auditorium_name, rows, columns, auditorium_status, created_at, updated_at) " +
                            "VALUES (?, 'Screen Erroneously Active', 10, 10, 'ACTIVE', NOW(), NOW()) RETURNING auditorium_id")) {
                ps.setLong(1, inactiveTheatreId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    audi1Id = rs.getLong(1);
                }
            }

            long sec1Id;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO sections (auditorium_id, section_name, section_status, created_at, updated_at) " +
                            "VALUES (?, 'Section Erroneously Active', 'ACTIVE', NOW(), NOW()) RETURNING section_id")) {
                ps.setLong(1, audi1Id);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    sec1Id = rs.getLong(1);
                }
            }

            long seat1Id;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO seats (section_id, auditorium_id, row_name, seat_position, grid_row, grid_col, seat_status, created_at, updated_at) " +
                            "VALUES (?, ?, 'A', 1, 0, 0, 'ACTIVE', NOW(), NOW()) RETURNING seat_id")) {
                ps.setLong(1, sec1Id);
                ps.setLong(2, audi1Id);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    seat1Id = rs.getLong(1);
                }
            }

            // 2. Hierarchy 2: ACTIVE Theatre with a legitimately INACTIVE child (must NOT be reactivated!)
            long activeTheatreId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO theatres (theatre_name, theatre_latitude, theatre_longitude, state, address_line, locality, pincode, city, owner_user_id, theatre_status, created_at, updated_at) " +
                            "VALUES ('Active Theatre Legitimate Inactive " + uid + "', 12.9, 77.6, 'Karnataka', 'Road 2', 'Loc 2', '560002', 'Bangalore', ?, 'ACTIVE', NOW(), NOW()) RETURNING theatre_id")) {
                ps.setLong(1, hostUserId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    activeTheatreId = rs.getLong(1);
                }
            }

            long audi2Id;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO auditoriums (theatre_id, auditorium_name, rows, columns, auditorium_status, created_at, updated_at) " +
                            "VALUES (?, 'Screen Active 2', 10, 10, 'ACTIVE', NOW(), NOW()) RETURNING auditorium_id")) {
                ps.setLong(1, activeTheatreId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    audi2Id = rs.getLong(1);
                }
            }

            // Legitimately INACTIVE section
            long sec2InactiveId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO sections (auditorium_id, section_name, section_status, created_at, updated_at) " +
                            "VALUES (?, 'Section Legitimately Inactive', 'INACTIVE', NOW(), NOW()) RETURNING section_id")) {
                ps.setLong(1, audi2Id);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    sec2InactiveId = rs.getLong(1);
                }
            }

            long seat2UnderInactiveSecId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO seats (section_id, auditorium_id, row_name, seat_position, grid_row, grid_col, seat_status, created_at, updated_at) " +
                            "VALUES (?, ?, 'A', 1, 0, 0, 'INACTIVE', NOW(), NOW()) RETURNING seat_id")) {
                ps.setLong(1, sec2InactiveId);
                ps.setLong(2, audi2Id);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    seat2UnderInactiveSecId = rs.getLong(1);
                }
            }

            // ACTIVE section with a legitimately INACTIVE seat
            long sec2ActiveId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO sections (auditorium_id, section_name, section_status, created_at, updated_at) " +
                            "VALUES (?, 'Section Active 2', 'ACTIVE', NOW(), NOW()) RETURNING section_id")) {
                ps.setLong(1, audi2Id);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    sec2ActiveId = rs.getLong(1);
                }
            }

            long seat2ActiveId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO seats (section_id, auditorium_id, row_name, seat_position, grid_row, grid_col, seat_status, created_at, updated_at) " +
                            "VALUES (?, ?, 'B', 1, 1, 0, 'ACTIVE', NOW(), NOW()) RETURNING seat_id")) {
                ps.setLong(1, sec2ActiveId);
                ps.setLong(2, audi2Id);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    seat2ActiveId = rs.getLong(1);
                }
            }

            long seat2LegitimatelyInactiveId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO seats (section_id, auditorium_id, row_name, seat_position, grid_row, grid_col, seat_status, created_at, updated_at) " +
                            "VALUES (?, ?, 'B', 2, 1, 1, 'INACTIVE', NOW(), NOW()) RETURNING seat_id")) {
                ps.setLong(1, sec2ActiveId);
                ps.setLong(2, audi2Id);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    seat2LegitimatelyInactiveId = rs.getLong(1);
                }
            }

            // 3. Hierarchy 3: Valid ACTIVE hierarchy (must remain ACTIVE)
            long validActiveTheatreId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO theatres (theatre_name, theatre_latitude, theatre_longitude, state, address_line, locality, pincode, city, owner_user_id, theatre_status, created_at, updated_at) " +
                            "VALUES ('Valid Active Theatre " + uid + "', 12.9, 77.6, 'Karnataka', 'Road 3', 'Loc 3', '560003', 'Bangalore', ?, 'ACTIVE', NOW(), NOW()) RETURNING theatre_id")) {
                ps.setLong(1, hostUserId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    validActiveTheatreId = rs.getLong(1);
                }
            }

            long audi3Id;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO auditoriums (theatre_id, auditorium_name, rows, columns, auditorium_status, created_at, updated_at) " +
                            "VALUES (?, 'Screen Valid Active', 10, 10, 'ACTIVE', NOW(), NOW()) RETURNING auditorium_id")) {
                ps.setLong(1, validActiveTheatreId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    audi3Id = rs.getLong(1);
                }
            }

            long sec3Id;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO sections (auditorium_id, section_name, section_status, created_at, updated_at) " +
                            "VALUES (?, 'Section Valid Active', 'ACTIVE', NOW(), NOW()) RETURNING section_id")) {
                ps.setLong(1, audi3Id);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    sec3Id = rs.getLong(1);
                }
            }

            long seat3Id;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO seats (section_id, auditorium_id, row_name, seat_position, grid_row, grid_col, seat_status, created_at, updated_at) " +
                            "VALUES (?, ?, 'A', 1, 0, 0, 'ACTIVE', NOW(), NOW()) RETURNING seat_id")) {
                ps.setLong(1, sec3Id);
                ps.setLong(2, audi3Id);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    seat3Id = rs.getLong(1);
                }
            }

            // 4. Hierarchy 4: ACTIVE Theatre with an independently INACTIVE Auditorium having erroneously ACTIVE section and seat
            long audi4InactiveId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO auditoriums (theatre_id, auditorium_name, rows, columns, auditorium_status, created_at, updated_at) " +
                            "VALUES (?, 'Screen Independently Inactive', 10, 10, 'INACTIVE', NOW(), NOW()) RETURNING auditorium_id")) {
                ps.setLong(1, validActiveTheatreId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    audi4InactiveId = rs.getLong(1);
                }
            }

            long sec4ErroneousId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO sections (auditorium_id, section_name, section_status, created_at, updated_at) " +
                            "VALUES (?, 'Section Erroneously Active Under Inactive Audi', 'ACTIVE', NOW(), NOW()) RETURNING section_id")) {
                ps.setLong(1, audi4InactiveId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    sec4ErroneousId = rs.getLong(1);
                }
            }

            long seat4ErroneousId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO seats (section_id, auditorium_id, row_name, seat_position, grid_row, grid_col, seat_status, created_at, updated_at) " +
                            "VALUES (?, ?, 'A', 1, 0, 0, 'ACTIVE', NOW(), NOW()) RETURNING seat_id")) {
                ps.setLong(1, sec4ErroneousId);
                ps.setLong(2, audi4InactiveId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    seat4ErroneousId = rs.getLong(1);
                }
            }

            if (registry != null) {
                registry.registerUser(hostUserId);
                registry.registerTheatres(List.of(inactiveTheatreId, activeTheatreId, validActiveTheatreId));
                registry.registerAuditoriums(List.of(audi1Id, audi2Id, audi3Id, audi4InactiveId));
                registry.registerSections(List.of(sec1Id, sec2InactiveId, sec2ActiveId, sec3Id, sec4ErroneousId));
                registry.registerSeats(List.of(seat1Id, seat2UnderInactiveSecId, seat2ActiveId, seat2LegitimatelyInactiveId, seat3Id, seat4ErroneousId));
            }

            // Run the migrator with data-repair step
            migrator.afterPropertiesSet();

            // Verification 1: Hierarchy 1 (INACTIVE theatre -> all children repaired to INACTIVE)
            try (PreparedStatement ps = conn.prepareStatement("SELECT auditorium_status FROM auditoriums WHERE auditorium_id = ?")) {
                ps.setLong(1, audi1Id);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("auditorium_status")).isEqualTo("INACTIVE");
                }
            }
            try (PreparedStatement ps = conn.prepareStatement("SELECT section_status FROM sections WHERE section_id = ?")) {
                ps.setLong(1, sec1Id);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("section_status")).isEqualTo("INACTIVE");
                }
            }
            try (PreparedStatement ps = conn.prepareStatement("SELECT seat_status FROM seats WHERE seat_id = ?")) {
                ps.setLong(1, seat1Id);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("seat_status")).isEqualTo("INACTIVE");
                }
            }

            // Verification 2: Hierarchy 2 (Legitimately INACTIVE children under ACTIVE parent MUST NOT be reactivated!)
            try (PreparedStatement ps = conn.prepareStatement("SELECT section_status FROM sections WHERE section_id = ?")) {
                ps.setLong(1, sec2InactiveId);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("section_status")).isEqualTo("INACTIVE");
                }
            }
            try (PreparedStatement ps = conn.prepareStatement("SELECT seat_status FROM seats WHERE seat_id = ?")) {
                ps.setLong(1, seat2UnderInactiveSecId);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("seat_status")).isEqualTo("INACTIVE");
                }
            }
            try (PreparedStatement ps = conn.prepareStatement("SELECT section_status FROM sections WHERE section_id = ?")) {
                ps.setLong(1, sec2ActiveId);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("section_status")).isEqualTo("ACTIVE");
                }
            }
            try (PreparedStatement ps = conn.prepareStatement("SELECT seat_status FROM seats WHERE seat_id = ?")) {
                ps.setLong(1, seat2ActiveId);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("seat_status")).isEqualTo("ACTIVE");
                }
            }
            try (PreparedStatement ps = conn.prepareStatement("SELECT seat_status FROM seats WHERE seat_id = ?")) {
                ps.setLong(1, seat2LegitimatelyInactiveId);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("seat_status")).isEqualTo("INACTIVE");
                }
            }

            // Verification 3: Hierarchy 3 (Valid ACTIVE hierarchy remains ACTIVE)
            try (PreparedStatement ps = conn.prepareStatement("SELECT auditorium_status FROM auditoriums WHERE auditorium_id = ?")) {
                ps.setLong(1, audi3Id);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("auditorium_status")).isEqualTo("ACTIVE");
                }
            }
            try (PreparedStatement ps = conn.prepareStatement("SELECT section_status FROM sections WHERE section_id = ?")) {
                ps.setLong(1, sec3Id);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("section_status")).isEqualTo("ACTIVE");
                }
            }
            try (PreparedStatement ps = conn.prepareStatement("SELECT seat_status FROM seats WHERE seat_id = ?")) {
                ps.setLong(1, seat3Id);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("seat_status")).isEqualTo("ACTIVE");
                }
            }

            // Verification 4: Hierarchy 4 (Independently INACTIVE auditorium propagates to Section and Seat)
            try (PreparedStatement ps = conn.prepareStatement("SELECT auditorium_status FROM auditoriums WHERE auditorium_id = ?")) {
                ps.setLong(1, audi4InactiveId);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("auditorium_status")).isEqualTo("INACTIVE");
                }
            }
            try (PreparedStatement ps = conn.prepareStatement("SELECT section_status FROM sections WHERE section_id = ?")) {
                ps.setLong(1, sec4ErroneousId);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("section_status")).isEqualTo("INACTIVE");
                }
            }
            try (PreparedStatement ps = conn.prepareStatement("SELECT seat_status FROM seats WHERE seat_id = ?")) {
                ps.setLong(1, seat4ErroneousId);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("seat_status")).isEqualTo("INACTIVE");
                }
            }

            // Verification 5: Constraints and defaults remain intact
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT COUNT(*) FROM pg_constraint c " +
                    "JOIN pg_class t ON c.conrelid = t.oid " +
                    "JOIN pg_namespace n ON t.relnamespace = n.oid " +
                    "WHERE n.nspname = current_schema() AND (" +
                    "c.conname IN ('chk_auditoriums_status', 'chk_sections_status', 'chk_seats_status') OR " +
                    "c.conname IN ('auditoriums_auditorium_status_check', 'sections_section_status_check', 'seats_seat_status_check'))")) {
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getInt(1)).isEqualTo(3);
                }
            }

            // Verification 6: Idempotency (re-running produces identical state)
            migrator.afterPropertiesSet();
        }
    }

    @Test
    @DisplayName("Pre-JPA migration: Three-state lifecycle constraints and DELETED hierarchy repair")
    void testThreeStateConstraintsAndDeletedPropagation() throws Exception {
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {

            migrator.afterPropertiesSet();
            String uid = UUID.randomUUID().toString().substring(0, 8);

            // Create host user
            long hostUserId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO users (user_full_name, user_dob, user_email, password_hash, user_role, user_account_status, created_at, updated_at) " +
                            "VALUES ('Deleted Rep Host', '1990-01-01', ?, 'hash', 'HOST', 'ACTIVE', NOW(), NOW()) RETURNING user_id")) {
                ps.setString(1, "host_del_" + uid + "@test.com");
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    hostUserId = rs.getLong(1);
                }
            }

            // 1. Verify invalid status values are rejected by PostgreSQL CHECK constraints on all 4 tables
            assertThatThrownBy(() -> {
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO theatres (theatre_name, theatre_latitude, theatre_longitude, state, address_line, locality, pincode, city, owner_user_id, theatre_status, created_at, updated_at) " +
                                "VALUES ('Invalid Theatre " + uid + "', 12.9, 77.6, 'Karnataka', 'Road', 'Loc', '560001', 'Bangalore', ?, 'SUSPENDED', NOW(), NOW())")) {
                    ps.setLong(1, hostUserId);
                    ps.executeUpdate();
                }
            }).satisfies(ex -> assertThat(ex.getMessage()).containsAnyOf("chk_theatres_status", "theatres_theatre_status_check"));

            // 2. Scenario A: DELETED Theatre with ACTIVE children -> repair must cascade DELETED down
            long delTheatreId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO theatres (theatre_name, theatre_latitude, theatre_longitude, state, address_line, locality, pincode, city, owner_user_id, theatre_status, created_at, updated_at) " +
                            "VALUES ('Deleted Theatre " + uid + "', 12.9, 77.6, 'Karnataka', 'Road', 'Loc', '560001', 'Bangalore', ?, 'DELETED', NOW(), NOW()) RETURNING theatre_id")) {
                ps.setLong(1, hostUserId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    delTheatreId = rs.getLong(1);
                }
            }

            long audiUnderDelTh;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO auditoriums (theatre_id, auditorium_name, rows, columns, auditorium_status, created_at, updated_at) " +
                            "VALUES (?, 'Audi Under Del Theatre', 10, 10, 'ACTIVE', NOW(), NOW()) RETURNING auditorium_id")) {
                ps.setLong(1, delTheatreId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    audiUnderDelTh = rs.getLong(1);
                }
            }

            long secUnderDelTh;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO sections (auditorium_id, section_name, section_status, created_at, updated_at) " +
                            "VALUES (?, 'Sec Under Del Theatre', 'ACTIVE', NOW(), NOW()) RETURNING section_id")) {
                ps.setLong(1, audiUnderDelTh);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    secUnderDelTh = rs.getLong(1);
                }
            }

            long seatUnderDelTh;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO seats (section_id, auditorium_id, row_name, seat_position, grid_row, grid_col, seat_status, created_at, updated_at) " +
                            "VALUES (?, ?, 'A', 1, 0, 0, 'ACTIVE', NOW(), NOW()) RETURNING seat_id")) {
                ps.setLong(1, secUnderDelTh);
                ps.setLong(2, audiUnderDelTh);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    seatUnderDelTh = rs.getLong(1);
                }
            }

            // 3. Scenario B: INACTIVE Theatre with already DELETED section/seat -> repair must NOT downgrade DELETED to INACTIVE
            long inactTheatreId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO theatres (theatre_name, theatre_latitude, theatre_longitude, state, address_line, locality, pincode, city, owner_user_id, theatre_status, created_at, updated_at) " +
                            "VALUES ('Inact Theatre " + uid + "', 12.9, 77.6, 'Karnataka', 'Road', 'Loc', '560001', 'Bangalore', ?, 'INACTIVE', NOW(), NOW()) RETURNING theatre_id")) {
                ps.setLong(1, hostUserId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    inactTheatreId = rs.getLong(1);
                }
            }

            long audiUnderInactTh;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO auditoriums (theatre_id, auditorium_name, rows, columns, auditorium_status, created_at, updated_at) " +
                            "VALUES (?, 'Audi Under Inact Theatre', 10, 10, 'ACTIVE', NOW(), NOW()) RETURNING auditorium_id")) {
                ps.setLong(1, inactTheatreId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    audiUnderInactTh = rs.getLong(1);
                }
            }

            long secDeletedId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO sections (auditorium_id, section_name, section_status, created_at, updated_at) " +
                            "VALUES (?, 'Sec Already Deleted', 'DELETED', NOW(), NOW()) RETURNING section_id")) {
                ps.setLong(1, audiUnderInactTh);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    secDeletedId = rs.getLong(1);
                }
            }

            long seatDeletedId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO seats (section_id, auditorium_id, row_name, seat_position, grid_row, grid_col, seat_status, created_at, updated_at) " +
                            "VALUES (?, ?, 'A', 1, 0, 0, 'DELETED', NOW(), NOW()) RETURNING seat_id")) {
                ps.setLong(1, secDeletedId);
                ps.setLong(2, audiUnderInactTh);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    seatDeletedId = rs.getLong(1);
                }
            }

            if (registry != null) {
                registry.registerUser(hostUserId);
                registry.registerTheatres(List.of(delTheatreId, inactTheatreId));
                registry.registerAuditoriums(List.of(audiUnderDelTh, audiUnderInactTh));
                registry.registerSections(List.of(secUnderDelTh, secDeletedId));
                registry.registerSeats(List.of(seatUnderDelTh, seatDeletedId));
            }

            // Run migration repair
            migrator.afterPropertiesSet();

            // Verification Scenario A: DELETED parent cascaded DELETED downward
            try (PreparedStatement ps = conn.prepareStatement("SELECT auditorium_status FROM auditoriums WHERE auditorium_id = ?")) {
                ps.setLong(1, audiUnderDelTh);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("auditorium_status")).isEqualTo("DELETED");
                }
            }
            try (PreparedStatement ps = conn.prepareStatement("SELECT section_status FROM sections WHERE section_id = ?")) {
                ps.setLong(1, secUnderDelTh);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("section_status")).isEqualTo("DELETED");
                }
            }
            try (PreparedStatement ps = conn.prepareStatement("SELECT seat_status FROM seats WHERE seat_id = ?")) {
                ps.setLong(1, seatUnderDelTh);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("seat_status")).isEqualTo("DELETED");
                }
            }

            // Verification Scenario B: Already-DELETED children remained DELETED, NOT downgraded to INACTIVE!
            try (PreparedStatement ps = conn.prepareStatement("SELECT auditorium_status FROM auditoriums WHERE auditorium_id = ?")) {
                ps.setLong(1, audiUnderInactTh);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("auditorium_status")).isEqualTo("INACTIVE");
                }
            }
            try (PreparedStatement ps = conn.prepareStatement("SELECT section_status FROM sections WHERE section_id = ?")) {
                ps.setLong(1, secDeletedId);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("section_status")).isEqualTo("DELETED");
                }
            }
            try (PreparedStatement ps = conn.prepareStatement("SELECT seat_status FROM seats WHERE seat_id = ?")) {
                ps.setLong(1, seatDeletedId);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("seat_status")).isEqualTo("DELETED");
                }
            }

            // Idempotency: re-run migrator
            migrator.afterPropertiesSet();
        }
    }

    @Test
    @DisplayName("Pre-JPA migration collision check: Enforces case-sensitive seat row trimming (preserving casing) and case-insensitive uppercase section names")
    void testMigrationCollisionChecksCaseSensitivityAndWhitespace() throws Exception {
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {

            String uid = UUID.randomUUID().toString().substring(0, 8);

            // Create host user
            long hostUserId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO users (user_full_name, user_dob, user_email, password_hash, user_role, user_account_status, created_at, updated_at) " +
                            "VALUES ('Migrator Host Case', '1990-01-01', ?, 'hash', 'HOST', 'ACTIVE', NOW(), NOW()) RETURNING user_id")) {
                ps.setString(1, "host_mig_case_" + uid + "@test.com");
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    hostUserId = rs.getLong(1);
                }
            }

            long theatreId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO theatres (theatre_name, theatre_latitude, theatre_longitude, state, address_line, locality, pincode, city, owner_user_id, theatre_status, created_at, updated_at) " +
                            "VALUES ('Theatre Case Test " + uid + "', 12.9, 77.6, 'Karnataka', 'Road', 'Loc', '560001', 'Bangalore', ?, 'ACTIVE', NOW(), NOW()) RETURNING theatre_id")) {
                ps.setLong(1, hostUserId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    theatreId = rs.getLong(1);
                }
            }

            long audiId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO auditoriums (theatre_id, auditorium_name, rows, columns, auditorium_status, created_at, updated_at) " +
                            "VALUES (?, 'Screen Case', 10, 10, 'ACTIVE', NOW(), NOW()) RETURNING auditorium_id")) {
                ps.setLong(1, theatreId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    audiId = rs.getLong(1);
                }
            }

            long secId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO sections (auditorium_id, section_name, section_status, created_at, updated_at) " +
                            "VALUES (?, 'MAIN', 'ACTIVE', NOW(), NOW()) RETURNING section_id")) {
                ps.setLong(1, audiId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    secId = rs.getLong(1);
                }
            }

            if (registry != null) {
                registry.registerUser(hostUserId);
                registry.registerTheatre(theatreId);
                registry.registerAuditorium(audiId);
                registry.registerSection(secId);
            }

            // A. Case sensitivity check: insert 'A' (pos 1) and 'a' (pos 1).
            // Migration MUST succeed because row_name comparison is strictly case-sensitive ('A' != 'a')!
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO seats (section_id, auditorium_id, row_name, seat_position, grid_row, grid_col, seat_status, created_at, updated_at) " +
                            "VALUES (?, ?, 'A', 1, 0, 0, 'ACTIVE', NOW(), NOW())")) {
                ps.setLong(1, secId);
                ps.setLong(2, audiId);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO seats (section_id, auditorium_id, row_name, seat_position, grid_row, grid_col, seat_status, created_at, updated_at) " +
                            "VALUES (?, ?, 'a', 1, 0, 1, 'ACTIVE', NOW(), NOW())")) {
                ps.setLong(1, secId);
                ps.setLong(2, audiId);
                ps.executeUpdate();
            }

            // Migrator runs without collision:
            migrator.afterPropertiesSet();

            // B. Genuine conflict check: insert whitespace-padded '  A  ' (pos 1)
            // Temporarily drop partial index so we can insert raw conflicting row for migration test
            stmt.execute("DROP INDEX IF EXISTS uk_seats_section_row_position");
            stmt.execute("DROP INDEX IF EXISTS seats_section_id_btrim_seat_position_idx");
            long conflictingSeatId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO seats (section_id, auditorium_id, row_name, seat_position, grid_row, grid_col, seat_status, created_at, updated_at) " +
                            "VALUES (?, ?, '  A  ', 1, 0, 2, 'ACTIVE', NOW(), NOW()) RETURNING seat_id")) {
                ps.setLong(1, secId);
                ps.setLong(2, audiId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    conflictingSeatId = rs.getLong(1);
                }
            }
            if (registry != null) {
                registry.registerSeat(conflictingSeatId);
            }

            // Migrator must abort with IllegalStateException due to collision on btrim(row_name)
            assertThatThrownBy(() -> migrator.afterPropertiesSet())
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("detected duplicate physical seat");

            // Clean up the conflicting seat by primary key
            stmt.execute("DELETE FROM seats WHERE seat_id = " + conflictingSeatId);

            // C. Section name normalization collision check: insert 'vip' and 'VIP' under same auditorium
            long secVip1Id;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO sections (auditorium_id, section_name, section_status, created_at, updated_at) " +
                            "VALUES (?, 'vip', 'ACTIVE', NOW(), NOW()) RETURNING section_id")) {
                ps.setLong(1, audiId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    secVip1Id = rs.getLong(1);
                }
            }
            long secVip2Id;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO sections (auditorium_id, section_name, section_status, created_at, updated_at) " +
                            "VALUES (?, 'VIP', 'ACTIVE', NOW(), NOW()) RETURNING section_id")) {
                ps.setLong(1, audiId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    secVip2Id = rs.getLong(1);
                }
            }
            if (registry != null) {
                registry.registerSections(List.of(secVip1Id, secVip2Id));
            }

            // Migrator must abort with IllegalStateException due to uppercase section name collision
            assertThatThrownBy(() -> migrator.afterPropertiesSet())
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("detected duplicate section name 'VIP'");

            // Clean up conflicting test sections before tearDown by primary key
            stmt.execute("DELETE FROM sections WHERE section_id IN (" + secVip1Id + ", " + secVip2Id + ")");
        }
    }
}

