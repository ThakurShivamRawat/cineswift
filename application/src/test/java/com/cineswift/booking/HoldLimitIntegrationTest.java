package com.cineswift.booking;

import com.cineswift.booking.api.dto.hold.CreateHoldRequest;
import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.booking.internal.repository.ShowSectionPriceRepository;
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
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class HoldLimitIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private HoldService holdService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ShowSectionPriceRepository showSectionPriceRepository;

    @Autowired
    private ShowInventoryProvisionerImpl showInventoryProvisioner;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;
    private User customer;
    private String customerToken;
    private Long showId;
    private final List<Long> seatIds = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        registry = registryProvider.getObject();
        String uid = UUID.randomUUID().toString().substring(0, 8);

        User host = userRepository.save(User.builder()
                .userFullName("Host " + uid)
                .userEmail("host_" + uid + "@test.com")
                .userDob(LocalDate.of(1990, 1, 1))
                .passwordHash(passwordEncoder.encode("Password123!"))
                .userRole(UserRole.HOST)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(host.getUserId());

        customer = userRepository.save(User.builder()
                .userFullName("Cust " + uid)
                .userEmail("cust_" + uid + "@test.com")
                .userDob(LocalDate.of(1995, 5, 20))
                .passwordHash(passwordEncoder.encode("Password123!"))
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(customer.getUserId());

        // Login to get customer JWT
        String loginJson = String.format("{\"email\":\"%s\",\"password\":\"Password123!\"}", customer.getUserEmail());
        MvcResult res = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson))
                .andExpect(status().isOk())
                .andReturn();
        customerToken = res.getResponse().getContentAsString().split("\"accessToken\":\"")[1].split("\"")[0];

        Long theatreId = jdbcTemplate.queryForObject(
                "INSERT INTO theatres (theatre_name, address_line, city, state, locality, pincode, theatre_latitude, theatre_longitude, owner_user_id, theatre_status, created_at, updated_at) " +
                        "VALUES (?, '100 Feet Rd', 'BLR', 'KA', 'Koramangala', '560034', 12.9, 77.6, ?, 'ACTIVE', NOW(), NOW()) RETURNING theatre_id",
                Long.class, "Theatre " + uid, host.getUserId());
        registry.registerTheatre(theatreId);

        Long auditoriumId = jdbcTemplate.queryForObject(
                "INSERT INTO auditoriums (theatre_id, auditorium_name, \"rows\", \"columns\", created_at, updated_at) " +
                        "VALUES (?, ?, 10, 15, NOW(), NOW()) RETURNING auditorium_id",
                Long.class, theatreId, "Aud " + uid);
        registry.registerAuditorium(auditoriumId);

        Long sectionId = jdbcTemplate.queryForObject(
                "INSERT INTO sections (auditorium_id, section_name, created_at, updated_at) " +
                        "VALUES (?, 'Balcony', NOW(), NOW()) RETURNING section_id",
                Long.class, auditoriumId);
        registry.registerSection(sectionId);

        seatIds.clear();
        for (int i = 1; i <= 15; i++) {
            Long sId = jdbcTemplate.queryForObject(
                    "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                            "VALUES (?, 'A', ?, 1, ?, NOW(), NOW()) RETURNING seat_id",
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
                .price(new BigDecimal("200.00"))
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
    @DisplayName("Hold Limit: Request with exactly 10 seats succeeds at service layer")
    void acquireHold_exactly10Seats_succeeds() {
        List<Long> tenSeats = seatIds.subList(0, 10);
        HoldResponse hold = holdService.acquireHold(showId, customer.getUserId(), tenSeats);

        assertThat(hold).isNotNull();
        assertThat(hold.getSeatIds()).hasSize(10);
        assertThat(hold.getTotalAmount()).isEqualByComparingTo("2000.00");
    }

    @Test
    @DisplayName("Hold Limit: Request with 11 seats is rejected with IllegalArgumentException at service layer")
    void acquireHold_11Seats_rejectedAtServiceLayer() {
        List<Long> elevenSeats = seatIds.subList(0, 11);

        assertThatThrownBy(() -> holdService.acquireHold(showId, customer.getUserId(), elevenSeats))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Maximum of 10 seats allowed per hold");
    }

    @Test
    @DisplayName("Hold Limit: HTTP POST /api/shows/{showId}/holds with 11 seats is rejected with HTTP 400 Bad Request")
    void postHold_11Seats_rejectedAtControllerValidation() throws Exception {
        String requestJson = "{\"seatIds\": [" + seatIds.subList(0, 11).stream().map(Object::toString).reduce((a, b) -> a + "," + b).orElse("") + "]}";

        mockMvc.perform(post("/api/shows/{showId}/holds", showId)
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson))
                .andExpect(status().isBadRequest());
    }
}
