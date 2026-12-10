package com.cineswift.booking;

import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.internal.entity.ShowInventory;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
import com.cineswift.booking.api.model.ShowInventoryStatus;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.booking.internal.repository.ShowInventoryRepository;
import com.cineswift.booking.internal.repository.ShowSectionPriceRepository;
import com.cineswift.booking.internal.service.HoldExpirationResult;
import com.cineswift.booking.internal.service.HoldExpirationService;
import com.cineswift.booking.internal.service.HoldExpirationWorker;
import com.cineswift.booking.internal.service.ShowInventoryProvisionerImpl;
import com.cineswift.test.util.TestFixtureRegistry;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class HoldExpirationWorkerIntegrationTest {

    @Autowired
    private HoldService holdService;

    @Autowired
    private HoldExpirationWorker holdExpirationWorker;

    @Autowired
    private HoldExpirationService holdExpirationService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private Clock clock;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ShowInventoryRepository showInventoryRepository;

    @Autowired
    private ShowSectionPriceRepository showSectionPriceRepository;

    @Autowired
    private ShowInventoryProvisionerImpl showInventoryProvisioner;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;
    private User customer;
    private Long showId;
    private Long auditoriumId;
    private Long sectionId;
    private final List<Long> seatIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();
        String uid = UUID.randomUUID().toString().substring(0, 8);

        User host = userRepository.save(User.builder()
                .userFullName("Worker Host " + uid)
                .userEmail("worker_h_" + uid + "@test.com")
                .userDob(LocalDate.of(1990, 1, 1))
                .passwordHash(passwordEncoder.encode("Password123!"))
                .userRole(UserRole.HOST)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(host.getUserId());

        customer = userRepository.save(User.builder()
                .userFullName("Worker Cust " + uid)
                .userEmail("worker_c_" + uid + "@test.com")
                .userDob(LocalDate.of(1995, 5, 20))
                .passwordHash(passwordEncoder.encode("Password123!"))
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(customer.getUserId());

        Long theatreId = jdbcTemplate.queryForObject(
                "INSERT INTO theatres (theatre_name, address_line, city, state, locality, pincode, theatre_latitude, theatre_longitude, owner_user_id, theatre_status, created_at, updated_at) " +
                        "VALUES (?, '100 Feet Rd', 'BLR', 'KA', 'Koramangala', '560034', 12.9, 77.6, ?, 'ACTIVE', NOW(), NOW()) RETURNING theatre_id",
                Long.class, "Worker Theatre " + uid, host.getUserId());
        registry.registerTheatre(theatreId);

        auditoriumId = jdbcTemplate.queryForObject(
                "INSERT INTO auditoriums (theatre_id, auditorium_name, \"rows\", \"columns\", auditorium_status, created_at, updated_at) " +
                        "VALUES (?, ?, 10, 10, 'ACTIVE', NOW(), NOW()) RETURNING auditorium_id",
                Long.class, theatreId, "Worker Aud " + uid);
        registry.registerAuditorium(auditoriumId);

        sectionId = jdbcTemplate.queryForObject(
                "INSERT INTO sections (auditorium_id, section_name, section_status, created_at, updated_at) " +
                        "VALUES (?, 'Balcony', 'ACTIVE', NOW(), NOW()) RETURNING section_id",
                Long.class, auditoriumId);
        registry.registerSection(sectionId);

        seatIds.clear();
        for (int i = 1; i <= 6; i++) {
            Long sId = jdbcTemplate.queryForObject(
                    "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, seat_status, created_at, updated_at) " +
                            "VALUES (?, 'A', ?, 1, ?, 'ACTIVE', NOW(), NOW()) RETURNING seat_id",
                    Long.class, sectionId, i, i);
            registry.registerSeat(sId);
            seatIds.add(sId);
        }

        Long certId = jdbcTemplate.queryForObject(
                "INSERT INTO certificates (certificate_symbol, certificate_description) " +
                        "VALUES (?, 'Universal') RETURNING certificate_id",
                Long.class, "U " + uid);
        registry.registerCertificate(certId);

        Long langId = jdbcTemplate.queryForObject(
                "INSERT INTO languages (language_name) " +
                        "VALUES (?) RETURNING language_id",
                Long.class, "Lang " + uid);
        registry.registerLanguage(langId);

        Long projId = jdbcTemplate.queryForObject(
                "INSERT INTO projections (projection_name, created_at, updated_at) " +
                        "VALUES (?, NOW(), NOW()) RETURNING projection_id",
                Long.class, "Proj " + uid);
        registry.registerProjection(projId);

        Long movieId = jdbcTemplate.queryForObject(
                "INSERT INTO movies (movie_title, movie_description, created_at, updated_at) " +
                        "VALUES (?, 'Desc', NOW(), NOW()) RETURNING movie_id",
                Long.class, "Movie " + uid);
        registry.registerMovie(movieId);

        jdbcTemplate.update("INSERT INTO movie_projection (movie_id, projection_id, created_at) VALUES (?, ?, NOW())", movieId, projId);
        registry.registerMovieProjection(movieId, projId);

        Long releaseId = 1L;
        jdbcTemplate.update(
                "INSERT INTO movie_releases (movie_id, movie_release_id, language_id, certificate_id, movie_duration, release_date, created_at, updated_at) " +
                        "VALUES (?, ?, ?, ?, 120, '2026-10-01', NOW(), NOW())",
                movieId, releaseId, langId, certId);
        registry.registerMovieRelease(movieId, releaseId);

        Long scheduleId = jdbcTemplate.queryForObject(
                "INSERT INTO schedules (theatre_id, from_date, to_date, booking_start_date, schedule_status, created_at, updated_at) " +
                        "VALUES (?, '2026-10-01', '2026-10-31', '2026-09-25', 'ACTIVE', NOW(), NOW()) RETURNING schedule_id",
                Long.class, theatreId);
        registry.registerSchedule(scheduleId);

        jdbcTemplate.update(
                "INSERT INTO schedule_movie_release (schedule_id, movie_id, movie_release_id, created_at) VALUES (?, ?, ?, NOW())",
                scheduleId, movieId, releaseId);
        registry.registerScheduleMovieRelease(scheduleId, movieId, releaseId);

        showId = jdbcTemplate.queryForObject(
                "INSERT INTO shows (schedule_id, movie_id, movie_release_id, auditorium_id, projection_id, show_date, show_start_time, show_status, created_at, updated_at) " +
                        "VALUES (?, ?, ?, ?, ?, '2026-10-15', '18:00:00', 'SCHEDULED', NOW(), NOW()) RETURNING show_id",
                Long.class, scheduleId, movieId, releaseId, auditoriumId, projId);
        registry.registerShow(showId);
        registry.registerShowInventoryCache(showId);

        ShowSectionPrice price = showSectionPriceRepository.save(ShowSectionPrice.builder()
                .showId(showId)
                .sectionId(sectionId)
                .price(new BigDecimal("150.00"))
                .build());
        registry.registerShowSectionPrice(price.getPriceId());

        showInventoryProvisioner.provisionInventoryForShow(showId, auditoriumId);
        registry.registerShowInventory(showId);
    }

    @AfterEach
    void tearDown() {
        if (registry != null) {
            registry.cleanUp();
        }
    }

    @Test
    @DisplayName("Hold Expiration Worker: Fully active hierarchy reclaims expired hold to AVAILABLE with cleared metadata")
    void reclaimSingleHoldGroup_expiredHold_reclaimedToAvailable() {
        List<Long> targetSeats = List.of(seatIds.get(0), seatIds.get(1));
        HoldResponse hold = holdService.acquireHold(showId, customer.getUserId(), targetSeats);

        // Manually age the hold in PostgreSQL relative to application Clock
        jdbcTemplate.update("UPDATE show_inventory SET hold_expires_at = ? WHERE hold_id = ?",
                Timestamp.from(clock.instant().minusSeconds(10)),
                hold.getHoldId());

        HoldExpirationResult result = holdExpirationWorker.reclaimSingleHoldGroup(hold.getHoldId());
        assertThat(result).isEqualTo(HoldExpirationResult.RECLAIMED);

        List<ShowInventory> rows = showInventoryRepository.findByShowIdAndSeatIdIn(showId, targetSeats);
        for (ShowInventory row : rows) {
            assertThat(row.getStatus()).isEqualTo(ShowInventoryStatus.AVAILABLE);
            assertThat(row.getHoldId()).isNull();
            assertThat(row.getHeldByUserId()).isNull();
            assertThat(row.getHoldExpiresAt()).isNull();
        }
    }

    @Test
    @DisplayName("Hold Expiration Worker: Inactive seat in expired hold is reclaimed to INACTIVE")
    void reclaimSingleHoldGroup_inactiveSeat_reclaimedToInactive() {
        List<Long> targetSeats = List.of(seatIds.get(2), seatIds.get(3));
        HoldResponse hold = holdService.acquireHold(showId, customer.getUserId(), targetSeats);

        // Deactivate seat 2
        jdbcTemplate.update("UPDATE seats SET seat_status = 'INACTIVE' WHERE seat_id = ?", seatIds.get(2));

        // Age hold to expired
        jdbcTemplate.update("UPDATE show_inventory SET hold_expires_at = ? WHERE hold_id = ?",
                Timestamp.from(clock.instant().minusSeconds(5)),
                hold.getHoldId());

        HoldExpirationResult result = holdExpirationWorker.reclaimSingleHoldGroup(hold.getHoldId());
        assertThat(result).isEqualTo(HoldExpirationResult.RECLAIMED);

        List<ShowInventory> rows = showInventoryRepository.findByShowIdAndSeatIdIn(showId, targetSeats);
        ShowInventory seat2Inv = rows.stream().filter(r -> r.getSeatId().equals(seatIds.get(2))).findFirst().orElseThrow();
        ShowInventory seat3Inv = rows.stream().filter(r -> r.getSeatId().equals(seatIds.get(3))).findFirst().orElseThrow();

        assertThat(seat2Inv.getStatus()).isEqualTo(ShowInventoryStatus.INACTIVE);
        assertThat(seat3Inv.getStatus()).isEqualTo(ShowInventoryStatus.AVAILABLE);
        // Metadata cleared for entire group
        assertThat(seat2Inv.getHoldId()).isNull();
        assertThat(seat3Inv.getHoldId()).isNull();
    }

    @Test
    @DisplayName("Hold Expiration Worker: Inactive Section with active seat is reclaimed to INACTIVE")
    void reclaimSingleHoldGroup_inactiveSection_reclaimedToInactive() {
        List<Long> targetSeats = List.of(seatIds.get(0));
        HoldResponse hold = holdService.acquireHold(showId, customer.getUserId(), targetSeats);

        // Deactivate Section
        jdbcTemplate.update("UPDATE sections SET section_status = 'INACTIVE' WHERE section_id = ?", sectionId);

        // Age hold to expired
        jdbcTemplate.update("UPDATE show_inventory SET hold_expires_at = ? WHERE hold_id = ?",
                Timestamp.from(clock.instant().minusSeconds(5)),
                hold.getHoldId());

        HoldExpirationResult result = holdExpirationWorker.reclaimSingleHoldGroup(hold.getHoldId());
        assertThat(result).isEqualTo(HoldExpirationResult.RECLAIMED);

        ShowInventory row = showInventoryRepository.findByShowIdAndSeatId(showId, seatIds.get(0)).orElseThrow();
        assertThat(row.getStatus()).isEqualTo(ShowInventoryStatus.INACTIVE);
        assertThat(row.getHoldId()).isNull();
        assertThat(row.getHeldByUserId()).isNull();
        assertThat(row.getHoldExpiresAt()).isNull();
    }

    @Test
    @DisplayName("Hold Expiration Worker: Inactive Auditorium reclaims all seats in hold to INACTIVE")
    void reclaimSingleHoldGroup_inactiveAuditorium_reclaimedToInactive() {
        List<Long> targetSeats = List.of(seatIds.get(1));
        HoldResponse hold = holdService.acquireHold(showId, customer.getUserId(), targetSeats);

        // Deactivate Auditorium
        jdbcTemplate.update("UPDATE auditoriums SET auditorium_status = 'INACTIVE' WHERE auditorium_id = ?", auditoriumId);

        // Age hold to expired
        jdbcTemplate.update("UPDATE show_inventory SET hold_expires_at = ? WHERE hold_id = ?",
                Timestamp.from(clock.instant().minusSeconds(5)),
                hold.getHoldId());

        HoldExpirationResult result = holdExpirationWorker.reclaimSingleHoldGroup(hold.getHoldId());
        assertThat(result).isEqualTo(HoldExpirationResult.RECLAIMED);

        ShowInventory row = showInventoryRepository.findByShowIdAndSeatId(showId, seatIds.get(1)).orElseThrow();
        assertThat(row.getStatus()).isEqualTo(ShowInventoryStatus.INACTIVE);
        assertThat(row.getHoldId()).isNull();
    }

    @Test
    @DisplayName("Hold Expiration Worker: Preserves BOOKED inventory and skips reclamation")
    void reclaimSingleHoldGroup_bookedRows_skipsReclamation() {
        List<Long> targetSeats = List.of(seatIds.get(4));
        HoldResponse hold = holdService.acquireHold(showId, customer.getUserId(), targetSeats);

        // Converted hold to BOOKED
        jdbcTemplate.update("UPDATE show_inventory SET status = 'BOOKED', hold_id = NULL, held_by_user_id = NULL, hold_expires_at = NULL WHERE show_id = ? AND seat_id = ?",
                showId, seatIds.get(4));

        HoldExpirationResult result = holdExpirationWorker.reclaimSingleHoldGroup(hold.getHoldId());
        assertThat(result).isEqualTo(HoldExpirationResult.SKIPPED);

        ShowInventory row = showInventoryRepository.findByShowIdAndSeatId(showId, seatIds.get(4)).orElseThrow();
        assertThat(row.getStatus()).isEqualTo(ShowInventoryStatus.BOOKED);
    }

    @Test
    @DisplayName("Hold Expiration Worker: Inconsistent group integrity fails safely without partial reclamation")
    void reclaimSingleHoldGroup_inconsistentGroup_failsSafely() {
        List<Long> targetSeats = List.of(seatIds.get(0), seatIds.get(1));
        HoldResponse hold = holdService.acquireHold(showId, customer.getUserId(), targetSeats);

        // Age hold
        jdbcTemplate.update("UPDATE show_inventory SET hold_expires_at = ? WHERE hold_id = ?",
                Timestamp.from(clock.instant().minusSeconds(10)),
                hold.getHoldId());

        // Corrupt one seat's owner to create an inconsistent group
        jdbcTemplate.update("UPDATE show_inventory SET held_by_user_id = 99999 WHERE show_id = ? AND seat_id = ?",
                showId, seatIds.get(0));

        HoldExpirationResult result = holdExpirationWorker.reclaimSingleHoldGroup(hold.getHoldId());
        assertThat(result).isEqualTo(HoldExpirationResult.FAILED);

        // Neither row was reclaimed
        ShowInventory row0 = showInventoryRepository.findByShowIdAndSeatId(showId, seatIds.get(0)).orElseThrow();
        ShowInventory row1 = showInventoryRepository.findByShowIdAndSeatId(showId, seatIds.get(1)).orElseThrow();
        assertThat(row0.getStatus()).isEqualTo(ShowInventoryStatus.HELD);
        assertThat(row1.getStatus()).isEqualTo(ShowInventoryStatus.HELD);
    }

    @Test
    @DisplayName("Hold Expiration Worker: Skips unexpired active hold")
    void reclaimSingleHoldGroup_unexpiredHold_skipped() {
        List<Long> targetSeats = List.of(seatIds.get(5));
        HoldResponse hold = holdService.acquireHold(showId, customer.getUserId(), targetSeats);

        HoldExpirationResult result = holdExpirationWorker.reclaimSingleHoldGroup(hold.getHoldId());
        assertThat(result).isEqualTo(HoldExpirationResult.SKIPPED);

        ShowInventory row = showInventoryRepository.findByShowIdAndSeatId(showId, seatIds.get(5)).orElseThrow();
        assertThat(row.getStatus()).isEqualTo(ShowInventoryStatus.HELD);
        assertThat(row.getHoldId()).isEqualTo(hold.getHoldId());
    }

    @Test
    @DisplayName("Hold Expiration Service: Startup drain recovers multiple expired holds using candidate tracking")
    void drainAllExpiredHoldsStartup_multipleExpiredHolds_allDrained() {
        List<Long> group1 = List.of(seatIds.get(0));
        List<Long> group2 = List.of(seatIds.get(1));
        HoldResponse hold1 = holdService.acquireHold(showId, customer.getUserId(), group1);
        HoldResponse hold2 = holdService.acquireHold(showId, customer.getUserId(), group2);

        // Age both to past
        jdbcTemplate.update("UPDATE show_inventory SET hold_expires_at = ? WHERE hold_id IN (?, ?)",
                Timestamp.from(clock.instant().minusSeconds(20)),
                hold1.getHoldId(), hold2.getHoldId());

        int totalReclaimed = holdExpirationService.drainAllExpiredHoldsStartup(1, 10);
        assertThat(totalReclaimed).isGreaterThanOrEqualTo(2);

        ShowInventory inv1 = showInventoryRepository.findByShowIdAndSeatId(showId, seatIds.get(0)).orElseThrow();
        ShowInventory inv2 = showInventoryRepository.findByShowIdAndSeatId(showId, seatIds.get(1)).orElseThrow();
        assertThat(inv1.getStatus()).isEqualTo(ShowInventoryStatus.AVAILABLE);
        assertThat(inv2.getStatus()).isEqualTo(ShowInventoryStatus.AVAILABLE);
    }
}
