package com.cineswift.theatre;

import com.cineswift.common.util.DatabaseConstraintUtils;
import com.cineswift.theatre.api.model.TheatreStatus;
import com.cineswift.theatre.internal.model.Auditorium;
import com.cineswift.theatre.internal.model.Seat;
import com.cineswift.theatre.internal.model.Section;
import com.cineswift.theatre.internal.model.Theatre;
import com.cineswift.theatre.internal.repository.AuditoriumRepository;
import com.cineswift.theatre.internal.repository.SeatRepository;
import com.cineswift.theatre.internal.repository.SectionRepository;
import com.cineswift.theatre.internal.repository.TheatreRepository;
import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
import com.cineswift.user.internal.model.User;
import com.cineswift.user.internal.repository.UserRepository;
import com.cineswift.test.util.TestFixtureRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class TheatreDatabaseConstraintsIntegrationTest {

    @Autowired
    private TheatreRepository theatreRepository;

    @Autowired
    private AuditoriumRepository auditoriumRepository;

    @Autowired
    private SectionRepository sectionRepository;

    @Autowired
    private SeatRepository seatRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private jakarta.persistence.EntityManager entityManager;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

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
    }

    private User createHostUser() {
        User user = userRepository.save(User.builder()
                .userFullName("Host User")
                .userDob(LocalDate.of(1990, 1, 1))
                .userEmail("host_" + UUID.randomUUID().toString().substring(0, 8) + "@theatredb.com")
                .passwordHash("hash")
                .userRole(UserRole.HOST)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        if (registry != null) {
            registry.registerUser(user.getUserId());
        }
        return user;
    }

    private Theatre createTheatre(Long hostUserId) {
        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Cinema " + UUID.randomUUID().toString().substring(0, 6))
                .theatreLatitude(12.9)
                .theatreLongitude(77.6)
                .theatreStatus(TheatreStatus.ACTIVE)
                .state("Karnataka")
                .city("Bangalore")
                .locality("Koramangala")
                .addressLine("100 Feet Rd")
                .pincode("560034")
                .ownerUserId(hostUserId)
                .build());
        if (registry != null) {
            registry.registerTheatre(theatre.getTheatreId());
        }
        return theatre;
    }

    @Test
    @DisplayName("Enforces uk_auditoriums_theatre_name unique constraint on duplicate auditorium name in theatre")
    void auditoriumDuplicateNameConstraintEnforced() {
        User host = createHostUser();
        Theatre theatre = createTheatre(host.getUserId());

        Auditorium aud = auditoriumRepository.saveAndFlush(Auditorium.builder()
                .theatre(theatre)
                .auditoriumName("Screen A")
                .rows(10)
                .columns(10)
                .build());
        if (registry != null) registry.registerAuditorium(aud.getAuditoriumId());

        assertThatThrownBy(() -> transactionTemplate.execute(status -> {
            auditoriumRepository.saveAndFlush(Auditorium.builder()
                    .theatre(theatre)
                    .auditoriumName("Screen A")
                    .rows(12)
                    .columns(12)
                    .build());
            return null;
        })).isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(ex -> assertThat(DatabaseConstraintUtils.isConstraintViolation(
                        (DataIntegrityViolationException) ex, "uk_auditoriums_theatre_name")).isTrue());
    }

    @Test
    @DisplayName("Enforces uk_sections_auditorium_name unique constraint on duplicate section name in auditorium")
    void sectionDuplicateNameConstraintEnforced() {
        User host = createHostUser();
        Theatre theatre = createTheatre(host.getUserId());
        Auditorium aud = auditoriumRepository.saveAndFlush(Auditorium.builder()
                .theatre(theatre)
                .auditoriumName("Screen B")
                .rows(10)
                .columns(10)
                .build());
        if (registry != null) registry.registerAuditorium(aud.getAuditoriumId());

        sectionRepository.saveAndFlush(Section.builder()
                .auditorium(aud)
                .sectionName("VIP")
                .build());

        assertThatThrownBy(() -> transactionTemplate.execute(status -> {
            sectionRepository.saveAndFlush(Section.builder()
                    .auditorium(aud)
                    .sectionName("VIP")
                    .build());
            return null;
        })).isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(ex -> assertThat(DatabaseConstraintUtils.isConstraintViolation(
                        (DataIntegrityViolationException) ex, "uk_sections_auditorium_name")).isTrue());
    }

    @Test
    @DisplayName("Enforces uk_seats_section_row_position on duplicate physical row + position in section")
    void seatRowPositionConstraintEnforced() {
        User host = createHostUser();
        Theatre theatre = createTheatre(host.getUserId());
        Auditorium aud = auditoriumRepository.saveAndFlush(Auditorium.builder()
                .theatre(theatre)
                .auditoriumName("Screen C")
                .rows(10)
                .columns(10)
                .build());
        if (registry != null) registry.registerAuditorium(aud.getAuditoriumId());

        Section section = sectionRepository.saveAndFlush(Section.builder()
                .auditorium(aud)
                .sectionName("Balcony")
                .build());

        seatRepository.saveAndFlush(Seat.builder()
                .section(section)
                .auditorium(aud)
                .rowName("A")
                .seatPosition(1)
                .gridRow(0)
                .gridCol(0)
                .build());

        assertThatThrownBy(() -> transactionTemplate.execute(status -> {
            seatRepository.saveAndFlush(Seat.builder()
                    .section(section)
                    .auditorium(aud)
                    .rowName("A")
                    .seatPosition(1)
                    .gridRow(1)
                    .gridCol(1)
                    .build());
            return null;
        })).isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(ex -> assertThat(DatabaseConstraintUtils.isConstraintViolation(
                        (DataIntegrityViolationException) ex, "uk_seats_section_row_position")).isTrue());
    }

    @Test
    @DisplayName("Enforces uk_seats_auditorium_grid on duplicate grid coordinate in auditorium")
    void seatGridConstraintEnforced() {
        User host = createHostUser();
        Theatre theatre = createTheatre(host.getUserId());
        Auditorium aud = auditoriumRepository.saveAndFlush(Auditorium.builder()
                .theatre(theatre)
                .auditoriumName("Screen D")
                .rows(10)
                .columns(10)
                .build());
        if (registry != null) registry.registerAuditorium(aud.getAuditoriumId());

        Section section = sectionRepository.saveAndFlush(Section.builder()
                .auditorium(aud)
                .sectionName("Standard")
                .build());

        seatRepository.saveAndFlush(Seat.builder()
                .section(section)
                .auditorium(aud)
                .rowName("B")
                .seatPosition(2)
                .gridRow(1)
                .gridCol(2)
                .build());

        assertThatThrownBy(() -> transactionTemplate.execute(status -> {
            seatRepository.saveAndFlush(Seat.builder()
                    .section(section)
                    .auditorium(aud)
                    .rowName("C")
                    .seatPosition(3)
                    .gridRow(1)
                    .gridCol(2)
                    .build());
            return null;
        })).isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(ex -> assertThat(DatabaseConstraintUtils.isConstraintViolation(
                        (DataIntegrityViolationException) ex, "uk_seats_auditorium_grid")).isTrue());
    }

    @Test
    @DisplayName("Enforces chk_auditoriums_status check constraint in PostgreSQL")
    void auditoriumStatusCheckConstraintEnforced() {
        User host = createHostUser();
        Theatre theatre = createTheatre(host.getUserId());

        assertThatThrownBy(() -> transactionTemplate.execute(status -> {
            entityManager.createNativeQuery("""
                    INSERT INTO auditoriums (theatre_id, auditorium_name, rows, columns, auditorium_status, created_at, updated_at)
                    VALUES (:tid, 'BadStatusAudi', 5, 5, 'INVALID_STATUS', NOW(), NOW())
                    """)
                    .setParameter("tid", theatre.getTheatreId())
                    .executeUpdate();
            return null;
        })).satisfies(ex -> assertCheckConstraintViolation(
                ex, "auditoriums", "auditorium_status", "chk_auditoriums_status", "auditoriums_auditorium_status_check"));
    }

    @Test
    @DisplayName("Enforces chk_sections_status check constraint in PostgreSQL")
    void sectionStatusCheckConstraintEnforced() {
        User host = createHostUser();
        Theatre theatre = createTheatre(host.getUserId());
        Auditorium aud = auditoriumRepository.saveAndFlush(Auditorium.builder()
                .theatre(theatre)
                .auditoriumName("Screen Check Sec")
                .rows(10)
                .columns(10)
                .build());
        if (registry != null) registry.registerAuditorium(aud.getAuditoriumId());

        assertThatThrownBy(() -> transactionTemplate.execute(status -> {
            entityManager.createNativeQuery("""
                    INSERT INTO sections (auditorium_id, section_name, section_status, created_at, updated_at)
                    VALUES (:aid, 'BadStatusSec', 'INVALID_STATUS', NOW(), NOW())
                    """)
                    .setParameter("aid", aud.getAuditoriumId())
                    .executeUpdate();
            return null;
        })).satisfies(ex -> assertCheckConstraintViolation(
                ex, "sections", "section_status", "chk_sections_status", "sections_section_status_check"));
    }

    @Test
    @DisplayName("Enforces chk_seats_status check constraint in PostgreSQL")
    void seatStatusCheckConstraintEnforced() {
        User host = createHostUser();
        Theatre theatre = createTheatre(host.getUserId());
        Auditorium aud = auditoriumRepository.saveAndFlush(Auditorium.builder()
                .theatre(theatre)
                .auditoriumName("Screen Check Seat")
                .rows(10)
                .columns(10)
                .build());
        if (registry != null) registry.registerAuditorium(aud.getAuditoriumId());
        Section sec = sectionRepository.saveAndFlush(Section.builder()
                .auditorium(aud)
                .sectionName("Standard Sec")
                .build());

        assertThatThrownBy(() -> transactionTemplate.execute(status -> {
            entityManager.createNativeQuery("""
                    INSERT INTO seats (section_id, auditorium_id, row_name, seat_position, grid_row, grid_col, seat_status, created_at, updated_at)
                    VALUES (:sid, :aid, 'Z', 1, 0, 0, 'INVALID_STATUS', NOW(), NOW())
                    """)
                    .setParameter("sid", sec.getSectionId())
                    .setParameter("aid", aud.getAuditoriumId())
                    .executeUpdate();
            return null;
        })).satisfies(ex -> assertCheckConstraintViolation(
                ex, "seats", "seat_status", "chk_seats_status", "seats_seat_status_check"));
    }

    private void assertCheckConstraintViolation(Throwable ex, String tableName, String checkDefFragment, String... constraintNames) {
        // 1. Dual-name matching via DatabaseConstraintUtils
        assertThat(DatabaseConstraintUtils.isConstraintViolation(ex, constraintNames))
                .withFailMessage("Expected constraint violation matching one of: " + java.util.Arrays.toString(constraintNames))
                .isTrue();

        // 2. SQLState verification (23514 = check_violation)
        java.sql.SQLException sqlException = extractSqlException(ex);
        assertThat((Throwable) sqlException).isNotNull();
        assertThat(sqlException.getSQLState())
                .withFailMessage("Expected SQLState 23514 (check_violation) but was " + sqlException.getSQLState())
                .isEqualTo("23514");

        // 3. Catalog semantic verification
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM pg_constraint c " +
                "JOIN pg_class t ON c.conrelid = t.oid " +
                "WHERE t.relname = ? AND c.contype = 'c' AND pg_get_constraintdef(c.oid) LIKE ?",
                Integer.class,
                tableName, "%" + checkDefFragment + "%"
        );
        assertThat(count).isGreaterThan(0);
    }

    private java.sql.SQLException extractSqlException(Throwable t) {
        Throwable curr = t;
        while (curr != null) {
            if (curr instanceof java.sql.SQLException sqlEx) {
                return sqlEx;
            }
            curr = curr.getCause();
        }
        return null;
    }
}
