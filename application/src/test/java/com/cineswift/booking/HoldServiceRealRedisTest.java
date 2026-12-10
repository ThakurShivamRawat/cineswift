package com.cineswift.booking;

import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.exception.HoldAccessDeniedException;
import com.cineswift.booking.api.exception.HoldNotFoundException;
import com.cineswift.booking.api.exception.SeatUnavailableException;
import com.cineswift.booking.api.model.ShowInventoryStatus;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.booking.internal.entity.ShowInventory;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
import com.cineswift.booking.internal.model.HoldSession;
import com.cineswift.booking.internal.redis.BookingRedisKeys;
import com.cineswift.booking.internal.repository.ShowInventoryRepository;
import com.cineswift.booking.internal.repository.ShowSectionPriceRepository;
import com.cineswift.show.api.spi.ShowInventoryProvisioner;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class HoldServiceRealRedisTest {

    @Autowired
    private HoldService holdService;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ShowSectionPriceRepository showSectionPriceRepository;

    @Autowired
    private ShowInventoryProvisioner showInventoryProvisioner;

    @Autowired
    private ShowInventoryRepository showInventoryRepository;

    @Autowired
    private org.springframework.beans.factory.ObjectProvider<com.cineswift.test.util.TestFixtureRegistry> registryProvider;

    private com.cineswift.test.util.TestFixtureRegistry registry;

    private Long userId1;
    private Long userId2;
    private Long theatreId;
    private Long auditoriumId;
    private Long sectionId;
    private Long seatId1;
    private Long seatId2;
    private Long seatId3;
    private Long showId;

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();
        String suffix = UUID.randomUUID().toString().substring(0, 8);

        // 1. Users
        userId1 = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1995-01-01', ?, 'hash', 'User 1', '1234567890', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "u1_" + suffix + "@test.com");

        userId2 = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1995-01-01', ?, 'hash', 'User 2', '1234567891', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "u2_" + suffix + "@test.com");

        // 2. Theatre & Auditorium
        theatreId = jdbcTemplate.queryForObject(
                "INSERT INTO theatres (theatre_name, address_line, city, state, locality, pincode, theatre_latitude, theatre_longitude, owner_user_id, theatre_status, created_at, updated_at) " +
                        "VALUES (?, '100 Feet Rd', 'BLR', 'KA', 'Koramangala', '560034', 12.9, 77.6, ?, 'ACTIVE', NOW(), NOW()) RETURNING theatre_id",
                Long.class, "Theatre " + suffix, userId1);

        auditoriumId = jdbcTemplate.queryForObject(
                "INSERT INTO auditoriums (theatre_id, auditorium_name, \"rows\", \"columns\", created_at, updated_at) " +
                        "VALUES (?, ?, 10, 10, NOW(), NOW()) RETURNING auditorium_id",
                Long.class, theatreId, "Aud " + suffix);

        sectionId = jdbcTemplate.queryForObject(
                "INSERT INTO sections (auditorium_id, section_name, created_at, updated_at) " +
                        "VALUES (?, 'Standard', NOW(), NOW()) RETURNING section_id",
                Long.class, auditoriumId);

        seatId1 = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'A', 1, 1, 1, NOW(), NOW()) RETURNING seat_id",
                Long.class, sectionId);

        seatId2 = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'A', 2, 1, 2, NOW(), NOW()) RETURNING seat_id",
                Long.class, sectionId);

        seatId3 = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'A', 3, 1, 3, NOW(), NOW()) RETURNING seat_id",
                Long.class, sectionId);

        // 3. Movie, Projection, Release, Schedule, Show
        Long certId = jdbcTemplate.queryForObject(
                "INSERT INTO certificates (certificate_symbol, certificate_description) " +
                        "VALUES (?, 'Universal') RETURNING certificate_id",
                Long.class, "U " + suffix);

        Long langId = jdbcTemplate.queryForObject(
                "INSERT INTO languages (language_name) " +
                        "VALUES (?) RETURNING language_id",
                Long.class, "Lang " + suffix);

        Long projId = jdbcTemplate.queryForObject(
                "INSERT INTO projections (projection_name, created_at, updated_at) " +
                        "VALUES (?, NOW(), NOW()) RETURNING projection_id",
                Long.class, "Proj " + suffix);

        Long movieId = jdbcTemplate.queryForObject(
                "INSERT INTO movies (movie_title, movie_description, created_at, updated_at) " +
                        "VALUES (?, 'Desc', NOW(), NOW()) RETURNING movie_id",
                Long.class, "Movie " + suffix);

        jdbcTemplate.update("INSERT INTO movie_projection (movie_id, projection_id, created_at) VALUES (?, ?, NOW())", movieId, projId);

        Long releaseId = 1L;
        jdbcTemplate.update(
                "INSERT INTO movie_releases (movie_id, movie_release_id, language_id, certificate_id, movie_duration, release_date, created_at, updated_at) " +
                        "VALUES (?, ?, ?, ?, 120, '2026-10-01', NOW(), NOW())",
                movieId, releaseId, langId, certId);

        Long scheduleId = jdbcTemplate.queryForObject(
                "INSERT INTO schedules (theatre_id, from_date, to_date, booking_start_date, schedule_status, created_at, updated_at) " +
                        "VALUES (?, '2026-10-01', '2026-10-31', '2026-09-25', 'ACTIVE', NOW(), NOW()) RETURNING schedule_id",
                Long.class, theatreId);

        jdbcTemplate.update(
                "INSERT INTO schedule_movie_release (schedule_id, movie_id, movie_release_id, created_at) VALUES (?, ?, ?, NOW())",
                scheduleId, movieId, releaseId);

        showId = jdbcTemplate.queryForObject(
                "INSERT INTO shows (schedule_id, movie_id, movie_release_id, auditorium_id, projection_id, show_date, show_start_time, show_status, created_at, updated_at) " +
                        "VALUES (?, ?, ?, ?, ?, '2026-10-15', '18:00:00', 'SCHEDULED', NOW(), NOW()) RETURNING show_id",
                Long.class, scheduleId, movieId, releaseId, auditoriumId, projId);

        // 4. Section Pricing
        showSectionPriceRepository.save(ShowSectionPrice.builder()
                .showId(showId)
                .sectionId(sectionId)
                .price(new BigDecimal("250.00"))
                .build());

        // 5. Provision persistent show inventory
        showInventoryProvisioner.provisionInventoryForShow(showId, auditoriumId);

        registry.registerUser(userId1);
        registry.registerUser(userId2);
        registry.registerTheatre(theatreId);
        registry.registerAuditorium(auditoriumId);
        registry.registerSection(sectionId);
        registry.registerSeat(seatId1);
        registry.registerSeat(seatId2);
        registry.registerSeat(seatId3);
        registry.registerCertificate(certId);
        registry.registerLanguage(langId);
        registry.registerProjection(projId);
        registry.registerMovie(movieId);
        registry.registerMovieProjection(movieId, projId);
        registry.registerMovieRelease(movieId, releaseId);
        registry.registerSchedule(scheduleId);
        registry.registerScheduleMovieRelease(scheduleId, movieId, releaseId);
        registry.registerShow(showId);
        registry.registerShowInventoryCache(showId);
    }

    @AfterEach
    void tearDown() {
        if (registry != null) {
            if (showId != null) {
                registry.registerBookings(jdbcTemplate.queryForList(
                        "SELECT booking_id FROM bookings WHERE show_id = ?", Long.class, showId));
            }
            registry.cleanUp();
        }
    }

    @Test
    @DisplayName("Fix 1: acquireHold is PostgreSQL authoritative and creates NO legacy Redis hold keys")
    void testAcquireHold_postgresAuthoritative_noLegacyRedisKeys() {
        List<Long> seats = List.of(seatId1, seatId2);
        HoldResponse hold = holdService.acquireHold(showId, userId1, seats);

        assertThat(hold.getHoldId()).isNotNull();
        assertThat(hold.getShowId()).isEqualTo(showId);
        assertThat(hold.getUserId()).isEqualTo(userId1);
        assertThat(hold.getSeatIds()).containsExactly(Math.min(seatId1, seatId2), Math.max(seatId1, seatId2));
        assertThat(hold.getTotalAmount()).isEqualByComparingTo(new BigDecimal("500.00"));

        // Verify PostgreSQL persistence
        List<ShowInventory> rows = showInventoryRepository.findByShowIdAndSeatIdIn(showId, seats);
        assertThat(rows).hasSize(2);
        for (ShowInventory row : rows) {
            assertThat(row.getStatus()).isEqualTo(ShowInventoryStatus.HELD);
            assertThat(row.getHoldId()).isEqualTo(hold.getHoldId());
            assertThat(row.getHeldByUserId()).isEqualTo(userId1);
            assertThat(row.getHoldExpiresAt()).isNotNull();
        }

        // Verify NO legacy Redis keys exist
        String sessionKey = "cineswift:{show:" + showId + "}:hold:" + hold.getHoldId();
        String seatKey1 = "cineswift:{show:" + showId + "}:seat:" + seatId1 + ":hold";
        String seatKey2 = "cineswift:{show:" + showId + "}:seat:" + seatId2 + ":hold";
        String indexKey = "cineswift:{show:" + showId + "}:active_holds";

        assertThat(stringRedisTemplate.hasKey(sessionKey)).isFalse();
        assertThat(stringRedisTemplate.hasKey(seatKey1)).isFalse();
        assertThat(stringRedisTemplate.hasKey(seatKey2)).isFalse();
        assertThat(stringRedisTemplate.hasKey(indexKey)).isFalse();
    }

    @Test
    @DisplayName("Fix 1: acquireHold conflict prevents second customer from acquiring held seat")
    void testAcquireHold_conflict() {
        holdService.acquireHold(showId, userId1, List.of(seatId1));

        assertThatThrownBy(() -> holdService.acquireHold(showId, userId2, List.of(seatId1, seatId2)))
                .isInstanceOf(SeatUnavailableException.class);

        // seatId2 must NOT be held (atomic all-or-nothing acquisition)
        ShowInventory inv2 = showInventoryRepository.findByShowIdAndSeatId(showId, seatId2).orElseThrow();
        assertThat(inv2.getStatus()).isEqualTo(ShowInventoryStatus.AVAILABLE);
        assertThat(inv2.getHoldId()).isNull();
    }

    @Test
    @DisplayName("Fix 1: releaseHold resets PostgreSQL inventory to AVAILABLE and evicts cache")
    void testReleaseHold_success() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1, seatId2));

        holdService.releaseHold(showId, hold.getHoldId(), userId1);

        // Verify PostgreSQL status
        List<ShowInventory> rows = showInventoryRepository.findByShowIdAndSeatIdIn(showId, List.of(seatId1, seatId2));
        for (ShowInventory row : rows) {
            assertThat(row.getStatus()).isEqualTo(ShowInventoryStatus.AVAILABLE);
            assertThat(row.getHoldId()).isNull();
            assertThat(row.getHeldByUserId()).isNull();
            assertThat(row.getHoldExpiresAt()).isNull();
        }

        // Another customer can now acquire the released seats
        HoldResponse newHold = holdService.acquireHold(showId, userId2, List.of(seatId1, seatId2));
        assertThat(newHold.getHoldId()).isNotNull();
    }

    @Test
    @DisplayName("Fix 1: releaseHold by non-owner is rejected with HoldAccessDeniedException")
    void testReleaseHold_nonOwnerRejected() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));

        assertThatThrownBy(() -> holdService.releaseHold(showId, hold.getHoldId(), userId2))
                .isInstanceOf(HoldAccessDeniedException.class);

        // Hold in PostgreSQL must remain intact
        ShowInventory inv = showInventoryRepository.findByShowIdAndSeatId(showId, seatId1).orElseThrow();
        assertThat(inv.getStatus()).isEqualTo(ShowInventoryStatus.HELD);
        assertThat(inv.getHeldByUserId()).isEqualTo(userId1);
    }

    @Test
    @DisplayName("Fix 1: getHoldSession reads authoritative state directly from PostgreSQL")
    void testGetHoldSession_readsFromPostgres() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));

        HoldSession session = holdService.getHoldSession(showId, hold.getHoldId(), userId1);
        assertThat(session).isNotNull();
        assertThat(session.getHoldId()).isEqualTo(hold.getHoldId());
        assertThat(session.getUserId()).isEqualTo(userId1);
        assertThat(session.getShowId()).isEqualTo(showId);
        assertThat(session.getStatus()).isEqualTo("HELD");
        assertThat(session.getSeatIds()).containsExactly(seatId1);
        assertThat(session.getTotalAmount()).isEqualTo("250.00");
    }

    @Test
    @DisplayName("Fix 1: getActiveHoldsCount reads authoritative active holds directly from PostgreSQL")
    void testGetActiveHoldsCount_postgresAuthoritative() {
        assertThat(holdService.getActiveHoldsCount(showId)).isEqualTo(0L);

        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));
        assertThat(holdService.getActiveHoldsCount(showId)).isEqualTo(1L);

        holdService.releaseHold(showId, hold.getHoldId(), userId1);
        assertThat(holdService.getActiveHoldsCount(showId)).isEqualTo(0L);
    }

    @Test
    @DisplayName("Fix 1: invalidateShowHolds resets all held rows to AVAILABLE and updates count")
    void testInvalidateShowHolds_resetsAllHeldRows() {
        holdService.acquireHold(showId, userId1, List.of(seatId1));
        holdService.acquireHold(showId, userId2, List.of(seatId2));

        assertThat(holdService.getActiveHoldsCount(showId)).isEqualTo(2L);

        holdService.invalidateShowHolds(showId);

        assertThat(holdService.getActiveHoldsCount(showId)).isEqualTo(0L);
        ShowInventory inv1 = showInventoryRepository.findByShowIdAndSeatId(showId, seatId1).orElseThrow();
        ShowInventory inv2 = showInventoryRepository.findByShowIdAndSeatId(showId, seatId2).orElseThrow();
        assertThat(inv1.getStatus()).isEqualTo(ShowInventoryStatus.AVAILABLE);
        assertThat(inv2.getStatus()).isEqualTo(ShowInventoryStatus.AVAILABLE);
    }
}
