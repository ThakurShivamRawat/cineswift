package com.cineswift.schedule;

import com.cineswift.schedule.api.model.ScheduleStatus;
import com.cineswift.schedule.internal.model.Schedule;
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
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ScheduleReactivationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ScheduleRepository scheduleRepository;

    @Autowired
    private TheatreRepository theatreRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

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

    private User createHost(UserAccountStatus status) {
        User user = userRepository.save(User.builder()
                .userFullName("Host " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1986, 6, 15))
                .userEmail("host_" + UUID.randomUUID().toString().substring(0, 8) + "@schedreact.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.HOST)
                .userAccountStatus(status)
                .build());
        if (registry != null) {
            registry.registerUser(user.getUserId());
        }
        return user;
    }

    private User createAdmin() {
        User user = userRepository.save(User.builder()
                .userFullName("Admin " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1982, 3, 10))
                .userEmail("admin_" + UUID.randomUUID().toString().substring(0, 8) + "@schedreact.com")
                .passwordHash(passwordEncoder.encode("AdminPass123!"))
                .userRole(UserRole.ADMIN)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        if (registry != null) {
            registry.registerUser(user.getUserId());
        }
        return user;
    }

    private User createCustomer() {
        User user = userRepository.save(User.builder()
                .userFullName("Customer " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1995, 5, 20))
                .userEmail("cust_" + UUID.randomUUID().toString().substring(0, 8) + "@schedreact.com")
                .passwordHash(passwordEncoder.encode("CustPass123!"))
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        if (registry != null) {
            registry.registerUser(user.getUserId());
        }
        return user;
    }

    private Theatre createTheatre(Long ownerUserId, TheatreStatus status) {
        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Cinema " + UUID.randomUUID().toString().substring(0, 6))
                .theatreLatitude(12.9716)
                .theatreLongitude(77.5946)
                .theatreStatus(status)
                .state("Karnataka")
                .city("Bangalore")
                .locality("MG Road")
                .addressLine("1 MG Road")
                .pincode("560001")
                .ownerUserId(ownerUserId)
                .build());
        if (registry != null) {
            registry.registerTheatre(theatre.getTheatreId());
        }
        return theatre;
    }

    private Schedule createSchedule(Long theatreId, ScheduleStatus status) {
        LocalDate friday = LocalDate.of(2026, 11, 20);
        LocalDate thursday = LocalDate.of(2026, 11, 26);
        Schedule schedule = scheduleRepository.save(Schedule.builder()
                .theatreId(theatreId)
                .fromDate(friday)
                .toDate(thursday)
                .bookingStartDate(friday.minusDays(2))
                .scheduleStatus(status)
                .build());
        if (registry != null) {
            registry.registerSchedule(schedule.getScheduleId());
        }
        return schedule;
    }

    private RequestPostProcessor adminAuth(Long userId) {
        return jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))
                .jwt(j -> j.subject(userId.toString()).claim("role", "ADMIN"));
    }

    private RequestPostProcessor hostAuth(Long userId) {
        return jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_HOST"))
                .jwt(j -> j.subject(userId.toString()).claim("role", "HOST"));
    }

    private RequestPostProcessor customerAuth(Long userId) {
        return jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                .jwt(j -> j.subject(userId.toString()).claim("role", "CUSTOMER"));
    }

    @Test
    @DisplayName("1. Host reactivates own INACTIVE schedule successfully")
    void hostReactivatesOwnInactiveSchedule_succeeds() throws Exception {
        User host = createHost(UserAccountStatus.ACTIVE);
        Theatre theatre = createTheatre(host.getUserId(), TheatreStatus.ACTIVE);
        Schedule schedule = createSchedule(theatre.getTheatreId(), ScheduleStatus.INACTIVE);

        mockMvc.perform(post("/api/schedules/{scheduleId}/reactivate", schedule.getScheduleId())
                        .with(hostAuth(host.getUserId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scheduleId").value(schedule.getScheduleId()))
                .andExpect(jsonPath("$.scheduleStatus").value("ACTIVE"));

        Schedule reloaded = scheduleRepository.findById(schedule.getScheduleId()).orElseThrow();
        assertThat(reloaded.getScheduleStatus()).isEqualTo(ScheduleStatus.ACTIVE);
    }

    @Test
    @DisplayName("2. Admin reactivates any INACTIVE schedule successfully")
    void adminReactivatesSchedule_succeeds() throws Exception {
        User host = createHost(UserAccountStatus.ACTIVE);
        User admin = createAdmin();
        Theatre theatre = createTheatre(host.getUserId(), TheatreStatus.ACTIVE);
        Schedule schedule = createSchedule(theatre.getTheatreId(), ScheduleStatus.INACTIVE);

        mockMvc.perform(post("/api/schedules/{scheduleId}/reactivate", schedule.getScheduleId())
                        .with(adminAuth(admin.getUserId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scheduleId").value(schedule.getScheduleId()))
                .andExpect(jsonPath("$.scheduleStatus").value("ACTIVE"));

        Schedule reloaded = scheduleRepository.findById(schedule.getScheduleId()).orElseThrow();
        assertThat(reloaded.getScheduleStatus()).isEqualTo(ScheduleStatus.ACTIVE);
    }

    @Test
    @DisplayName("3. Non-owner host cannot reactivate another host's schedule (403 Forbidden)")
    void nonOwnerHostReactivatesSchedule_returnsForbidden() throws Exception {
        User hostA = createHost(UserAccountStatus.ACTIVE);
        User hostB = createHost(UserAccountStatus.ACTIVE);
        Theatre theatre = createTheatre(hostA.getUserId(), TheatreStatus.ACTIVE);
        Schedule schedule = createSchedule(theatre.getTheatreId(), ScheduleStatus.INACTIVE);

        mockMvc.perform(post("/api/schedules/{scheduleId}/reactivate", schedule.getScheduleId())
                        .with(hostAuth(hostB.getUserId())))
                .andExpect(status().isForbidden());

        Schedule reloaded = scheduleRepository.findById(schedule.getScheduleId()).orElseThrow();
        assertThat(reloaded.getScheduleStatus()).isEqualTo(ScheduleStatus.INACTIVE);
    }

    @Test
    @DisplayName("4. Customer cannot reactivate schedule (403 Forbidden)")
    void customerReactivatesSchedule_returnsForbidden() throws Exception {
        User host = createHost(UserAccountStatus.ACTIVE);
        User customer = createCustomer();
        Theatre theatre = createTheatre(host.getUserId(), TheatreStatus.ACTIVE);
        Schedule schedule = createSchedule(theatre.getTheatreId(), ScheduleStatus.INACTIVE);

        mockMvc.perform(post("/api/schedules/{scheduleId}/reactivate", schedule.getScheduleId())
                        .with(customerAuth(customer.getUserId())))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("5. Reactivate schedule with INACTIVE theatre fails with 409 Conflict")
    void reactivateSchedule_withInactiveTheatre_returnsConflict() throws Exception {
        User host = createHost(UserAccountStatus.ACTIVE);
        Theatre theatre = createTheatre(host.getUserId(), TheatreStatus.INACTIVE);
        Schedule schedule = createSchedule(theatre.getTheatreId(), ScheduleStatus.INACTIVE);

        mockMvc.perform(post("/api/schedules/{scheduleId}/reactivate", schedule.getScheduleId())
                        .with(hostAuth(host.getUserId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("is INACTIVE")));

        Schedule reloaded = scheduleRepository.findById(schedule.getScheduleId()).orElseThrow();
        assertThat(reloaded.getScheduleStatus()).isEqualTo(ScheduleStatus.INACTIVE);
    }

    @Test
    @DisplayName("6. Reactivate schedule with DISABLED host fails with 409 Conflict")
    void reactivateSchedule_withDisabledHost_returnsConflict() throws Exception {
        User host = createHost(UserAccountStatus.DISABLED);
        User admin = createAdmin();
        Theatre theatre = createTheatre(host.getUserId(), TheatreStatus.ACTIVE);
        Schedule schedule = createSchedule(theatre.getTheatreId(), ScheduleStatus.INACTIVE);

        mockMvc.perform(post("/api/schedules/{scheduleId}/reactivate", schedule.getScheduleId())
                        .with(adminAuth(admin.getUserId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("is not an active host")));

        Schedule reloaded = scheduleRepository.findById(schedule.getScheduleId()).orElseThrow();
        assertThat(reloaded.getScheduleStatus()).isEqualTo(ScheduleStatus.INACTIVE);
    }

    @Test
    @DisplayName("7. Reactivate EXPIRED schedule fails with 409 Conflict")
    void reactivateSchedule_withExpiredSchedule_returnsConflict() throws Exception {
        User host = createHost(UserAccountStatus.ACTIVE);
        Theatre theatre = createTheatre(host.getUserId(), TheatreStatus.ACTIVE);
        Schedule schedule = createSchedule(theatre.getTheatreId(), ScheduleStatus.EXPIRED);

        mockMvc.perform(post("/api/schedules/{scheduleId}/reactivate", schedule.getScheduleId())
                        .with(hostAuth(host.getUserId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Cannot reactivate an EXPIRED schedule")));

        Schedule reloaded = scheduleRepository.findById(schedule.getScheduleId()).orElseThrow();
        assertThat(reloaded.getScheduleStatus()).isEqualTo(ScheduleStatus.EXPIRED);
    }

    @Test
    @DisplayName("8. Reactivate DRAFT schedule via reactivate endpoint fails with 409 Conflict")
    void reactivateSchedule_withDraftSchedule_returnsConflict() throws Exception {
        User host = createHost(UserAccountStatus.ACTIVE);
        Theatre theatre = createTheatre(host.getUserId(), TheatreStatus.ACTIVE);
        Schedule schedule = createSchedule(theatre.getTheatreId(), ScheduleStatus.DRAFT);

        mockMvc.perform(post("/api/schedules/{scheduleId}/reactivate", schedule.getScheduleId())
                        .with(hostAuth(host.getUserId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Cannot reactivate a DRAFT schedule")));

        Schedule reloaded = scheduleRepository.findById(schedule.getScheduleId()).orElseThrow();
        assertThat(reloaded.getScheduleStatus()).isEqualTo(ScheduleStatus.DRAFT);
    }

    @Test
    @DisplayName("9. Reactivate schedule that is already ACTIVE is idempotent")
    void reactivateSchedule_alreadyActive_isIdempotent() throws Exception {
        User host = createHost(UserAccountStatus.ACTIVE);
        Theatre theatre = createTheatre(host.getUserId(), TheatreStatus.ACTIVE);
        Schedule schedule = createSchedule(theatre.getTheatreId(), ScheduleStatus.ACTIVE);

        mockMvc.perform(post("/api/schedules/{scheduleId}/reactivate", schedule.getScheduleId())
                        .with(hostAuth(host.getUserId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scheduleStatus").value("ACTIVE"));
    }

    @Test
    @DisplayName("10. Ownership transfer rejects previous owner and allows new owner to reactivate")
    void ownershipTransfer_rejectsPreviousOwner_allowsNewOwner() throws Exception {
        User hostA = createHost(UserAccountStatus.ACTIVE);
        User hostB = createHost(UserAccountStatus.ACTIVE);
        Theatre theatre = createTheatre(hostA.getUserId(), TheatreStatus.ACTIVE);
        Schedule schedule = createSchedule(theatre.getTheatreId(), ScheduleStatus.INACTIVE);

        // 1. Transfer theatre ownership from hostA to hostB
        theatre.setOwnerUserId(hostB.getUserId());
        theatreRepository.save(theatre);

        // 2. Previous owner (hostA) attempts to reactivate -> 403 Forbidden
        mockMvc.perform(post("/api/schedules/{scheduleId}/reactivate", schedule.getScheduleId())
                        .with(hostAuth(hostA.getUserId())))
                .andExpect(status().isForbidden());

        // Verify schedule remains INACTIVE
        Schedule intermediate = scheduleRepository.findById(schedule.getScheduleId()).orElseThrow();
        assertThat(intermediate.getScheduleStatus()).isEqualTo(ScheduleStatus.INACTIVE);

        // 3. New owner (hostB) attempts to reactivate -> 200 OK
        mockMvc.perform(post("/api/schedules/{scheduleId}/reactivate", schedule.getScheduleId())
                        .with(hostAuth(hostB.getUserId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scheduleId").value(schedule.getScheduleId()))
                .andExpect(jsonPath("$.scheduleStatus").value("ACTIVE"));

        // Verify schedule is now ACTIVE
        Schedule reloaded = scheduleRepository.findById(schedule.getScheduleId()).orElseThrow();
        assertThat(reloaded.getScheduleStatus()).isEqualTo(ScheduleStatus.ACTIVE);
    }
}
