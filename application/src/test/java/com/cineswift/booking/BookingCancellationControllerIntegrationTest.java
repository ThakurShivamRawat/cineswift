package com.cineswift.booking;

import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.dto.booking.CreateBookingRequest;
import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class BookingCancellationControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private HoldService holdService;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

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
    private User admin;
    private String customerToken;
    private String adminToken;
    private Long showId;
    private final List<Long> seatIds = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        registry = registryProvider.getObject();
        String uid = UUID.randomUUID().toString().substring(0, 8);

        // Host
        User host = userRepository.save(User.builder()
                .userFullName("Ctrl Host " + uid)
                .userEmail("ctrl_h_" + uid + "@test.com")
                .userDob(LocalDate.of(1990, 1, 1))
                .passwordHash(passwordEncoder.encode("Password123!"))
                .userRole(UserRole.HOST)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(host.getUserId());

        // Customer
        String custEmail = "ctrl_c_" + uid + "@test.com";
        customer = userRepository.save(User.builder()
                .userFullName("Ctrl Cust " + uid)
                .userEmail(custEmail)
                .userDob(LocalDate.of(1995, 5, 20))
                .passwordHash(passwordEncoder.encode("Password123!"))
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(customer.getUserId());

        // Admin
        String adminEmail = "ctrl_a_" + uid + "@test.com";
        admin = userRepository.save(User.builder()
                .userFullName("Ctrl Admin " + uid)
                .userEmail(adminEmail)
                .userDob(LocalDate.of(1985, 3, 10))
                .passwordHash(passwordEncoder.encode("Password123!"))
                .userRole(UserRole.ADMIN)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(admin.getUserId());

        // Acquire JWT tokens
        MvcResult custLoginRes = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"email\": \"%s\", \"password\": \"Password123!\"}", custEmail)))
                .andExpect(status().isOk())
                .andReturn();
        customerToken = custLoginRes.getResponse().getContentAsString().split("\"accessToken\":\"")[1].split("\"")[0];

        MvcResult adminLoginRes = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"email\": \"%s\", \"password\": \"Password123!\"}", adminEmail)))
                .andExpect(status().isOk())
                .andReturn();
        adminToken = adminLoginRes.getResponse().getContentAsString().split("\"accessToken\":\"")[1].split("\"")[0];

        // Theatre Hierarchy
        Long theatreId = jdbcTemplate.queryForObject(
                "INSERT INTO theatres (theatre_name, address_line, city, state, locality, pincode, theatre_latitude, theatre_longitude, owner_user_id, theatre_status, created_at, updated_at) " +
                        "VALUES (?, '100 Feet Rd', 'BLR', 'KA', 'Koramangala', '560034', 12.9, 77.6, ?, 'ACTIVE', NOW(), NOW()) RETURNING theatre_id",
                Long.class, "Ctrl Theatre " + uid, host.getUserId());
        registry.registerTheatre(theatreId);

        Long auditoriumId = jdbcTemplate.queryForObject(
                "INSERT INTO auditoriums (theatre_id, auditorium_name, \"rows\", \"columns\", auditorium_status, created_at, updated_at) " +
                        "VALUES (?, ?, 10, 10, 'ACTIVE', NOW(), NOW()) RETURNING auditorium_id",
                Long.class, theatreId, "Ctrl Aud " + uid);
        registry.registerAuditorium(auditoriumId);

        Long sectionId = jdbcTemplate.queryForObject(
                "INSERT INTO sections (auditorium_id, section_name, section_status, created_at, updated_at) " +
                        "VALUES (?, 'Balcony', 'ACTIVE', NOW(), NOW()) RETURNING section_id",
                Long.class, auditoriumId);
        registry.registerSection(sectionId);

        seatIds.clear();
        for (int i = 1; i <= 20; i++) {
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
                        "VALUES (?, ?, ?, ?, ?, '2026-10-20', '18:00:00', 'SCHEDULED', NOW(), NOW()) RETURNING show_id",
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

    private Long createBookingForCustomer(int seatIndex) {
        HoldResponse hold = holdService.acquireHold(showId, customer.getUserId(), List.of(seatIds.get(seatIndex)));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customer.getUserId());
        registry.registerBooking(booking.getBookingId());
        return booking.getBookingId();
    }

    @Test
    @DisplayName("HTTP Boundary: 1-character nonblank reason returns HTTP 200 for CUSTOMER (PUT and POST)")
    void cancelBooking_oneCharReason_customerHttp200() throws Exception {
        Long bookingIdPut = createBookingForCustomer(0);
        mockMvc.perform(put("/api/bookings/" + bookingIdPut + "/cancel")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cancellationReason\": \"C\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.cancellationReason").value("C"));

        Long bookingIdPost = createBookingForCustomer(1);
        mockMvc.perform(post("/api/bookings/" + bookingIdPost + "/cancel")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cancellationReason\": \"P\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.cancellationReason").value("P"));
    }

    @Test
    @DisplayName("HTTP Boundary: 1-character nonblank reason returns HTTP 200 for ADMIN")
    void cancelBooking_oneCharReason_adminHttp200() throws Exception {
        Long bookingId = createBookingForCustomer(2);
        mockMvc.perform(put("/api/bookings/" + bookingId + "/cancel")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cancellationReason\": \"A\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.cancellationReason").value("A"));
    }

    @Test
    @DisplayName("HTTP Boundary: 100-character reason returns HTTP 200 for CUSTOMER and ADMIN")
    void cancelBooking_hundredCharReason_http200() throws Exception {
        String reason100 = "R".repeat(100);

        // Customer
        Long bookingCust = createBookingForCustomer(3);
        mockMvc.perform(put("/api/bookings/" + bookingCust + "/cancel")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"cancellationReason\": \"%s\"}", reason100)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.cancellationReason").value(reason100));

        // Admin
        Long bookingAdmin = createBookingForCustomer(4);
        mockMvc.perform(post("/api/bookings/" + bookingAdmin + "/cancel")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"cancellationReason\": \"%s\"}", reason100)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.cancellationReason").value(reason100));
    }

    @Test
    @DisplayName("HTTP Boundary: 101-character reason returns HTTP 400 for CUSTOMER and ADMIN")
    void cancelBooking_hundredAndOneCharReason_http400() throws Exception {
        String reason101 = "R".repeat(101);

        // Customer
        Long bookingCust = createBookingForCustomer(5);
        mockMvc.perform(put("/api/bookings/" + bookingCust + "/cancel")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"cancellationReason\": \"%s\"}", reason101)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // Admin
        Long bookingAdmin = createBookingForCustomer(6);
        mockMvc.perform(post("/api/bookings/" + bookingAdmin + "/cancel")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"cancellationReason\": \"%s\"}", reason101)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("HTTP Boundary: Blank reason returns HTTP 400 for CUSTOMER and ADMIN")
    void cancelBooking_blankReason_http400() throws Exception {
        // Customer empty string
        Long bookingCust1 = createBookingForCustomer(7);
        mockMvc.perform(put("/api/bookings/" + bookingCust1 + "/cancel")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cancellationReason\": \"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // Customer whitespace only
        Long bookingCust2 = createBookingForCustomer(8);
        mockMvc.perform(put("/api/bookings/" + bookingCust2 + "/cancel")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cancellationReason\": \"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // Admin empty string
        Long bookingAdmin1 = createBookingForCustomer(9);
        mockMvc.perform(post("/api/bookings/" + bookingAdmin1 + "/cancel")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cancellationReason\": \"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // Admin whitespace only
        Long bookingAdmin2 = createBookingForCustomer(10);
        mockMvc.perform(post("/api/bookings/" + bookingAdmin2 + "/cancel")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cancellationReason\": \"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("HTTP Boundary: Missing reason returns HTTP 400 for CUSTOMER and ADMIN")
    void cancelBooking_missingReason_http400() throws Exception {
        // Customer null reason
        Long bookingCust1 = createBookingForCustomer(11);
        mockMvc.perform(put("/api/bookings/" + bookingCust1 + "/cancel")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cancellationReason\": null}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // Customer empty json body
        Long bookingCust2 = createBookingForCustomer(12);
        mockMvc.perform(put("/api/bookings/" + bookingCust2 + "/cancel")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // Admin null reason
        Long bookingAdmin1 = createBookingForCustomer(13);
        mockMvc.perform(post("/api/bookings/" + bookingAdmin1 + "/cancel")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cancellationReason\": null}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // Admin empty json body
        Long bookingAdmin2 = createBookingForCustomer(14);
        mockMvc.perform(post("/api/bookings/" + bookingAdmin2 + "/cancel")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }
}
