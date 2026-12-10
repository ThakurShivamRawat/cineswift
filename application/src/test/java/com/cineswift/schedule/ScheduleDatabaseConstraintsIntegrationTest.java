package com.cineswift.schedule;

import com.cineswift.common.util.DatabaseConstraintUtils;
import com.cineswift.movie.internal.repository.CertificateRepository;
import com.cineswift.movie.internal.repository.LanguageRepository;
import com.cineswift.movie.internal.repository.MovieReleaseRepository;
import com.cineswift.movie.internal.repository.MovieRepository;
import com.cineswift.schedule.api.model.ScheduleStatus;
import com.cineswift.schedule.internal.model.Schedule;
import com.cineswift.schedule.internal.model.ScheduleMovieRelease;
import com.cineswift.schedule.internal.model.ScheduleMovieReleaseId;
import com.cineswift.schedule.internal.repository.ScheduleMovieReleaseRepository;
import com.cineswift.schedule.internal.repository.ScheduleRepository;
import com.cineswift.test.util.TestFixtureRegistry;
import com.cineswift.theatre.api.model.TheatreStatus;
import com.cineswift.theatre.internal.model.Theatre;
import com.cineswift.theatre.internal.repository.TheatreRepository;
import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
import com.cineswift.user.internal.model.User;
import com.cineswift.user.internal.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class ScheduleDatabaseConstraintsIntegrationTest {

    @Autowired
    private ScheduleRepository scheduleRepository;

    @Autowired
    private ScheduleMovieReleaseRepository scheduleMovieReleaseRepository;

    @Autowired
    private TheatreRepository theatreRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private LanguageRepository languageRepository;

    @Autowired
    private CertificateRepository certificateRepository;

    @Autowired
    private MovieReleaseRepository movieReleaseRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private TestFixtureRegistry registry;

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();
    }

    @AfterEach
    void tearDown() {
        if (registry != null) {
            registry.cleanUp();
        }
    }

    private Theatre createTheatre() {
        User host = userRepository.save(User.builder()
                .userFullName("Host")
                .userDob(LocalDate.of(1990, 1, 1))
                .userEmail("sched_db_" + UUID.randomUUID().toString().substring(0, 8) + "@example.com")
                .passwordHash("hash")
                .userRole(UserRole.HOST)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(host.getUserId());

        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Cinema " + UUID.randomUUID().toString().substring(0, 6))
                .theatreLatitude(12.9)
                .theatreLongitude(77.6)
                .theatreStatus(TheatreStatus.ACTIVE)
                .state("KA")
                .city("BLR")
                .locality("Loc")
                .addressLine("Addr")
                .pincode("560001")
                .ownerUserId(host.getUserId())
                .build());
        registry.registerTheatre(theatre.getTheatreId());
        return theatre;
    }

    @Test
    @DisplayName("Enforces uk_schedules_theatre_dates on duplicate (theatre_id, from_date, to_date)")
    void scheduleDateUniquenessEnforced() {
        Theatre theatre = createTheatre();
        LocalDate friday = LocalDate.of(2026, 10, 23);
        LocalDate thursday = LocalDate.of(2026, 10, 29);

        Schedule s = scheduleRepository.saveAndFlush(Schedule.builder()
                .theatreId(theatre.getTheatreId())
                .fromDate(friday)
                .toDate(thursday)
                .bookingStartDate(friday.minusDays(2))
                .scheduleStatus(ScheduleStatus.DRAFT)
                .build());
        registry.registerSchedule(s.getScheduleId());

        assertThatThrownBy(() -> transactionTemplate.execute(status -> {
            scheduleRepository.saveAndFlush(Schedule.builder()
                    .theatreId(theatre.getTheatreId())
                    .fromDate(friday)
                    .toDate(thursday)
                    .bookingStartDate(friday.minusDays(2))
                    .scheduleStatus(ScheduleStatus.DRAFT)
                    .build());
            return null;
        })).isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(ex -> assertThat(DatabaseConstraintUtils.isConstraintViolation(
                        (DataIntegrityViolationException) ex, "uk_schedules_theatre_dates")).isTrue());
    }

    @Test
    @DisplayName("Enforces fk_schedules_theatre on non-existent theatre_id")
    void scheduleTheatreForeignKeyEnforced() {
        LocalDate friday = LocalDate.of(2026, 10, 23);
        LocalDate thursday = LocalDate.of(2026, 10, 29);

        assertThatThrownBy(() -> transactionTemplate.execute(status -> {
            scheduleRepository.saveAndFlush(Schedule.builder()
                    .theatreId(-999L)
                    .fromDate(friday)
                    .toDate(thursday)
                    .bookingStartDate(friday.minusDays(2))
                    .scheduleStatus(ScheduleStatus.DRAFT)
                    .build());
            return null;
        })).isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(ex -> assertThat(DatabaseConstraintUtils.isConstraintViolation(
                        (DataIntegrityViolationException) ex, "fk_schedules_theatre")).isTrue());
    }

    @Test
    @DisplayName("Enforces fk_schedule_movie_release_movie_release on non-existent movie_release")
    void scheduleMovieReleaseForeignKeyEnforced() {
        Theatre theatre = createTheatre();
        LocalDate friday = LocalDate.of(2026, 10, 23);
        LocalDate thursday = LocalDate.of(2026, 10, 29);

        Schedule schedule = scheduleRepository.saveAndFlush(Schedule.builder()
                .theatreId(theatre.getTheatreId())
                .fromDate(friday)
                .toDate(thursday)
                .bookingStartDate(friday.minusDays(2))
                .scheduleStatus(ScheduleStatus.DRAFT)
                .build());
        registry.registerSchedule(schedule.getScheduleId());

        assertThatThrownBy(() -> transactionTemplate.execute(status -> {
            scheduleMovieReleaseRepository.saveAndFlush(ScheduleMovieRelease.builder()
                    .id(new ScheduleMovieReleaseId(schedule.getScheduleId(), -999L, -999L))
                    .schedule(schedule)
                    .build());
            return null;
        })).isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(ex -> assertThat(DatabaseConstraintUtils.isConstraintViolation(
                        (DataIntegrityViolationException) ex, "fk_schedule_movie_release_movie_release")).isTrue());
    }

    @Test
    @DisplayName("Enforces chk_schedules_status permits INACTIVE")
    void scheduleStatusConstraintPermitsInactive() {
        Theatre theatre = createTheatre();
        LocalDate friday = LocalDate.of(2026, 11, 6);
        LocalDate thursday = LocalDate.of(2026, 11, 12);

        Schedule s = scheduleRepository.saveAndFlush(Schedule.builder()
                .theatreId(theatre.getTheatreId())
                .fromDate(friday)
                .toDate(thursday)
                .bookingStartDate(friday.minusDays(2))
                .scheduleStatus(ScheduleStatus.INACTIVE)
                .build());
        registry.registerSchedule(s.getScheduleId());

        Schedule loaded = scheduleRepository.findById(s.getScheduleId()).orElseThrow();
        assertThat(loaded.getScheduleStatus()).isEqualTo(ScheduleStatus.INACTIVE);
    }

    @Test
    @DisplayName("Enforces chk_schedules_status rejects invalid status values")
    void scheduleStatusConstraintRejectsInvalidStatus() {
        Theatre theatre = createTheatre();
        LocalDate friday = LocalDate.of(2026, 11, 13);
        LocalDate thursday = LocalDate.of(2026, 11, 19);

        assertThatThrownBy(() -> jdbcTemplate.execute(String.format(
                "INSERT INTO schedules (theatre_id, from_date, to_date, booking_start_date, schedule_status, created_at, updated_at) " +
                        "VALUES (%d, '%s', '%s', '%s', 'INVALID_STATUS', NOW(), NOW())",
                theatre.getTheatreId(), friday, thursday, friday.minusDays(2))))
                .isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(ex -> assertThat(DatabaseConstraintUtils.isConstraintViolation(
                        (DataIntegrityViolationException) ex, "chk_schedules_status", "schedules_schedule_status_check")).isTrue());
    }
}
