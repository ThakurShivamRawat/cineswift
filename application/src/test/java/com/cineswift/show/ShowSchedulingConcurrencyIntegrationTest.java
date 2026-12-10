package com.cineswift.show;

import com.cineswift.show.api.dto.CreateShowRequest;
import com.cineswift.show.api.dto.ShowResponse;
import com.cineswift.show.api.exception.ShowTimeConflictException;
import com.cineswift.show.internal.coordinator.ShowScheduleCoordinator;
import com.cineswift.test.util.TestFixtureRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class ShowSchedulingConcurrencyIntegrationTest {

    @Autowired
    private ShowScheduleCoordinator showScheduleCoordinator;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;

    private Long hostUserId;
    private Long auditoriumId;
    private Long movieId;
    private Long releaseId;
    private Long scheduleId;
    private Long projId;

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();

        String suffix = UUID.randomUUID().toString().substring(0, 8);

        hostUserId = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1990-01-01', ?, 'hash', 'Show Host', '1234567890', 'HOST', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "show_h_" + suffix + "@test.com");
        registry.registerUser(hostUserId);

        Long theatreId = jdbcTemplate.queryForObject(
                "INSERT INTO theatres (theatre_name, address_line, city, state, locality, pincode, theatre_latitude, theatre_longitude, owner_user_id, theatre_status, created_at, updated_at) " +
                        "VALUES (?, '100 Feet Rd', 'BLR', 'KA', 'Koramangala', '560034', 12.9, 77.6, ?, 'ACTIVE', NOW(), NOW()) RETURNING theatre_id",
                Long.class, "Theatre " + suffix, hostUserId);
        registry.registerTheatre(theatreId);

        auditoriumId = jdbcTemplate.queryForObject(
                "INSERT INTO auditoriums (theatre_id, auditorium_name, \"rows\", \"columns\", created_at, updated_at) " +
                        "VALUES (?, ?, 10, 10, NOW(), NOW()) RETURNING auditorium_id",
                Long.class, theatreId, "Aud " + suffix);
        registry.registerAuditorium(auditoriumId);

        Long sectionId = jdbcTemplate.queryForObject(
                "INSERT INTO sections (auditorium_id, section_name, created_at, updated_at) " +
                        "VALUES (?, 'Standard', NOW(), NOW()) RETURNING section_id",
                Long.class, auditoriumId);
        registry.registerSection(sectionId);

        jdbcTemplate.update(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'A', 1, 1, 1, NOW(), NOW())",
                sectionId);

        Long certId = jdbcTemplate.queryForObject(
                "INSERT INTO certificates (certificate_symbol, certificate_description) " +
                        "VALUES (?, 'Universal') RETURNING certificate_id",
                Long.class, "U " + suffix);
        registry.registerCertificate(certId);

        Long langId = jdbcTemplate.queryForObject(
                "INSERT INTO languages (language_name) " +
                        "VALUES (?) RETURNING language_id",
                Long.class, "Lang " + suffix);
        registry.registerLanguage(langId);

        projId = jdbcTemplate.queryForObject(
                "INSERT INTO projections (projection_name, created_at, updated_at) " +
                        "VALUES (?, NOW(), NOW()) RETURNING projection_id",
                Long.class, "Proj " + suffix);
        registry.registerProjection(projId);

        movieId = jdbcTemplate.queryForObject(
                "INSERT INTO movies (movie_title, movie_description, created_at, updated_at) " +
                        "VALUES (?, 'Desc', NOW(), NOW()) RETURNING movie_id",
                Long.class, "Movie " + suffix);
        registry.registerMovie(movieId);

        jdbcTemplate.update("INSERT INTO movie_projection (movie_id, projection_id, created_at) VALUES (?, ?, NOW())", movieId, projId);
        registry.registerMovieProjection(movieId, projId);

        releaseId = 1L;
        jdbcTemplate.update(
                "INSERT INTO movie_releases (movie_id, movie_release_id, language_id, certificate_id, movie_duration, release_date, created_at, updated_at) " +
                        "VALUES (?, ?, ?, ?, 120, '2026-10-01', NOW(), NOW())",
                movieId, releaseId, langId, certId);
        registry.registerMovieRelease(movieId, releaseId);

        scheduleId = jdbcTemplate.queryForObject(
                "INSERT INTO schedules (theatre_id, from_date, to_date, booking_start_date, schedule_status, created_at, updated_at) " +
                        "VALUES (?, '2026-10-01', '2026-10-31', '2026-09-25', 'ACTIVE', NOW(), NOW()) RETURNING schedule_id",
                Long.class, theatreId);
        registry.registerSchedule(scheduleId);

        jdbcTemplate.update(
                "INSERT INTO schedule_movie_release (schedule_id, movie_id, movie_release_id, created_at) VALUES (?, ?, ?, NOW())",
                scheduleId, movieId, releaseId);
        registry.registerScheduleMovieRelease(scheduleId, movieId, releaseId);
    }

    @AfterEach
    void tearDown() {
        if (registry != null) {
            if (scheduleId != null) {
                List<Long> showIds = jdbcTemplate.queryForList(
                        "SELECT show_id FROM shows WHERE schedule_id = ?", Long.class, scheduleId);
                showIds.forEach(registry::registerShow);
                showIds.forEach(registry::registerShowInventoryCache);
            }
            registry.cleanUp();
        }
    }

    @Test
    @DisplayName("Concurrent creation of overlapping shows in same auditorium: exactly 1 succeeds, 1 gets ShowTimeConflictException")
    void concurrentOverlappingShowCreationSerialized() throws Exception {
        LocalDate showDate = LocalDate.of(2026, 10, 20);
        LocalTime startTime = LocalTime.of(14, 0);

        CreateShowRequest req1 = CreateShowRequest.builder()
                .scheduleId(scheduleId)
                .auditoriumId(auditoriumId)
                .movieId(movieId)
                .movieReleaseId(releaseId)
                .projectionId(projId)
                .showDate(showDate)
                .showStartTime(startTime)
                .build();

        CreateShowRequest req2 = CreateShowRequest.builder()
                .scheduleId(scheduleId)
                .auditoriumId(auditoriumId)
                .movieId(movieId)
                .movieReleaseId(releaseId)
                .projectionId(projId)
                .showDate(showDate)
                .showStartTime(LocalTime.of(15, 0)) // Overlaps: 14:00-16:00 vs 15:00-17:00
                .build();

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch latch = new CountDownLatch(1);

        Future<Object> f1 = executor.submit(() -> {
            latch.await();
            try {
                return showScheduleCoordinator.createShow(req1, hostUserId, false);
            } catch (Exception e) {
                return e;
            }
        });

        Future<Object> f2 = executor.submit(() -> {
            latch.await();
            try {
                return showScheduleCoordinator.createShow(req2, hostUserId, false);
            } catch (Exception e) {
                return e;
            }
        });

        latch.countDown();
        executor.shutdown();
        assertThat(executor.awaitTermination(5, TimeUnit.SECONDS)).isTrue();

        Object r1 = f1.get();
        Object r2 = f2.get();

        int successes = 0;
        int conflicts = 0;

        for (Object r : List.of(r1, r2)) {
            if (r instanceof ShowResponse) {
                successes++;
            } else if (r instanceof ShowTimeConflictException) {
                conflicts++;
            }
        }

        assertThat(successes).isEqualTo(1);
        assertThat(conflicts).isEqualTo(1);
    }

    @Test
    @DisplayName("Adjacent non-overlapping show creation in same auditorium succeeds for both")
    void adjacentNonOverlappingShowsBothSucceed() {
        LocalDate showDate = LocalDate.of(2026, 10, 20);

        CreateShowRequest req1 = CreateShowRequest.builder()
                .scheduleId(scheduleId)
                .auditoriumId(auditoriumId)
                .movieId(movieId)
                .movieReleaseId(releaseId)
                .projectionId(projId)
                .showDate(showDate)
                .showStartTime(LocalTime.of(10, 0)) // 10:00 - 12:00
                .build();

        CreateShowRequest req2 = CreateShowRequest.builder()
                .scheduleId(scheduleId)
                .auditoriumId(auditoriumId)
                .movieId(movieId)
                .movieReleaseId(releaseId)
                .projectionId(projId)
                .showDate(showDate)
                .showStartTime(LocalTime.of(12, 0)) // 12:00 - 14:00 (boundary touches, allowed)
                .build();

        ShowResponse s1 = showScheduleCoordinator.createShow(req1, hostUserId, false);
        ShowResponse s2 = showScheduleCoordinator.createShow(req2, hostUserId, false);

        assertThat(s1).isNotNull();
        assertThat(s2).isNotNull();
        assertThat(s1.getShowId()).isNotEqualTo(s2.getShowId());
    }
}

