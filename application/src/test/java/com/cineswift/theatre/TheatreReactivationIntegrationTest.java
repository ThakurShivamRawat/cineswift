package com.cineswift.theatre;

import com.cineswift.common.exception.ConflictException;
import com.cineswift.theatre.api.model.AuditoriumStatus;
import com.cineswift.theatre.api.model.SeatStatus;
import com.cineswift.theatre.api.model.SectionStatus;
import com.cineswift.theatre.api.model.TheatreStatus;
import com.cineswift.theatre.api.service.AuditoriumService;
import com.cineswift.theatre.api.service.SeatService;
import com.cineswift.theatre.api.service.SectionService;
import com.cineswift.theatre.api.service.TheatreService;
import com.cineswift.theatre.internal.model.Auditorium;
import com.cineswift.theatre.internal.model.Seat;
import com.cineswift.theatre.internal.model.Section;
import com.cineswift.theatre.internal.model.Theatre;
import com.cineswift.theatre.internal.repository.AuditoriumRepository;
import com.cineswift.theatre.internal.repository.SeatRepository;
import com.cineswift.theatre.internal.repository.SectionRepository;
import com.cineswift.theatre.internal.repository.TheatreRepository;
import com.cineswift.test.util.TestFixtureRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.ObjectProvider;
import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
import com.cineswift.user.internal.model.User;
import com.cineswift.user.internal.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class TheatreReactivationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TheatreService theatreService;

    @Autowired
    private AuditoriumService auditoriumService;

    @Autowired
    private SectionService sectionService;

    @Autowired
    private SeatService seatService;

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
                .userEmail("host_" + UUID.randomUUID().toString().substring(0, 8) + "@reactivate.com")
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
                .userEmail("admin_" + UUID.randomUUID().toString().substring(0, 8) + "@reactivate.com")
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
                .userDob(LocalDate.of(1996, 7, 25))
                .userEmail("cust_" + UUID.randomUUID().toString().substring(0, 8) + "@reactivate.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        if (registry != null) {
            registry.registerUser(user.getUserId());
        }
        return user;
    }

    private RequestPostProcessor adminAuth(Long userId) {
        return jwt()
                .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ADMIN"))
                .jwt(j -> j.subject(userId.toString()).claim("role", "ADMIN"));
    }

    private RequestPostProcessor hostAuth(Long userId) {
        return jwt()
                .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_HOST"))
                .jwt(j -> j.subject(userId.toString()).claim("role", "HOST"));
    }

    private RequestPostProcessor customerAuth(Long userId) {
        return jwt()
                .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_CUSTOMER"))
                .jwt(j -> j.subject(userId.toString()).claim("role", "CUSTOMER"));
    }

    private record InactiveHierarchy(Theatre theatre, Auditorium auditorium, Section section, Seat seat) {}

    private InactiveHierarchy createInactiveHierarchy(Long hostUserId) {
        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Reactivate Cinema " + UUID.randomUUID().toString().substring(0, 6))
                .theatreLatitude(12.9716)
                .theatreLongitude(77.5946)
                .theatreStatus(TheatreStatus.INACTIVE)
                .state("Karnataka")
                .city("Bangalore")
                .locality("Koramangala")
                .addressLine("80 Feet Rd")
                .pincode("560034")
                .ownerUserId(hostUserId)
                .build());

        Auditorium auditorium = auditoriumRepository.save(Auditorium.builder()
                .theatre(theatre)
                .auditoriumName("Screen 1")
                .rows(10)
                .columns(10)
                .auditoriumStatus(AuditoriumStatus.INACTIVE)
                .build());

        Section section = sectionRepository.save(Section.builder()
                .auditorium(auditorium)
                .sectionName("Prime")
                .sectionStatus(SectionStatus.INACTIVE)
                .build());

        Seat seat = seatRepository.save(Seat.builder()
                .section(section)
                .rowName("A")
                .seatPosition(1)
                .gridRow(0)
                .gridCol(0)
                .seatStatus(SeatStatus.INACTIVE)
                .build());

        if (registry != null) {
            registry.registerTheatre(theatre.getTheatreId());
            registry.registerAuditorium(auditorium.getAuditoriumId());
            registry.registerSection(section.getSectionId());
            registry.registerSeat(seat.getSeatId());
        }

        return new InactiveHierarchy(theatre, auditorium, section, seat);
    }

    @Test
    @DisplayName("1. Reactivate theatre succeeds when owner is active HOST; fails if owner is inactive")
    void reactivateTheatreRequiresActiveHost() {
        User inactiveHost = createHost(UserAccountStatus.DISABLED);
        User admin = createAdmin();
        InactiveHierarchy fixtureInactive = createInactiveHierarchy(inactiveHost.getUserId());

        // Fails when owner is not active
        assertThatThrownBy(() -> theatreService.reactivateTheatre(fixtureInactive.theatre().getTheatreId(), admin.getUserId()))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("not an active host");

        // Succeeds when owner is active HOST
        User activeHost = createHost(UserAccountStatus.ACTIVE);
        InactiveHierarchy fixtureActive = createInactiveHierarchy(activeHost.getUserId());

        theatreService.reactivateTheatre(fixtureActive.theatre().getTheatreId(), admin.getUserId());
        Theatre reactivated = theatreRepository.findById(fixtureActive.theatre().getTheatreId()).orElseThrow();
        assertThat(reactivated.getTheatreStatus()).isEqualTo(TheatreStatus.ACTIVE);
    }

    @Test
    @DisplayName("2. Bottom-up ancestor validation across full hierarchy")
    void bottomUpReactivationHierarchyValidation() {
        User activeHost = createHost(UserAccountStatus.ACTIVE);
        User admin = createAdmin();
        InactiveHierarchy fixture = createInactiveHierarchy(activeHost.getUserId());

        // Trying to reactivate seat fails because section, audi, theatre are INACTIVE
        assertThatThrownBy(() -> seatService.reactivateSeat(fixture.seat().getSeatId(), admin.getUserId()))
                .isInstanceOf(ConflictException.class);

        // Trying to reactivate section fails because audi and theatre are INACTIVE
        assertThatThrownBy(() -> sectionService.reactivateSection(fixture.section().getSectionId(), admin.getUserId()))
                .isInstanceOf(ConflictException.class);

        // Trying to reactivate auditorium fails because theatre is INACTIVE
        assertThatThrownBy(() -> auditoriumService.reactivateAuditorium(fixture.auditorium().getAuditoriumId(), admin.getUserId()))
                .isInstanceOf(ConflictException.class);

        // Step 1: Reactivate Theatre -> succeeds
        theatreService.reactivateTheatre(fixture.theatre().getTheatreId(), admin.getUserId());
        assertThat(theatreRepository.findById(fixture.theatre().getTheatreId()).orElseThrow().getTheatreStatus())
                .isEqualTo(TheatreStatus.ACTIVE);

        // Child auditorium is still INACTIVE
        assertThat(auditoriumRepository.findById(fixture.auditorium().getAuditoriumId()).orElseThrow().getAuditoriumStatus())
                .isEqualTo(AuditoriumStatus.INACTIVE);

        // Step 2: Reactivate Auditorium -> now succeeds because parent theatre is ACTIVE
        auditoriumService.reactivateAuditorium(fixture.auditorium().getAuditoriumId(), admin.getUserId());
        assertThat(auditoriumRepository.findById(fixture.auditorium().getAuditoriumId()).orElseThrow().getAuditoriumStatus())
                .isEqualTo(AuditoriumStatus.ACTIVE);

        // Child section is still INACTIVE
        assertThat(sectionRepository.findById(fixture.section().getSectionId()).orElseThrow().getSectionStatus())
                .isEqualTo(SectionStatus.INACTIVE);

        // Step 3: Reactivate Section -> now succeeds because audi & theatre are ACTIVE
        sectionService.reactivateSection(fixture.section().getSectionId(), admin.getUserId());
        assertThat(sectionRepository.findById(fixture.section().getSectionId()).orElseThrow().getSectionStatus())
                .isEqualTo(SectionStatus.ACTIVE);

        // Child seat is still INACTIVE
        assertThat(seatRepository.findById(fixture.seat().getSeatId()).orElseThrow().getSeatStatus())
                .isEqualTo(SeatStatus.INACTIVE);

        // Step 4: Reactivate Seat -> now succeeds because section, audi, & theatre are ACTIVE
        seatService.reactivateSeat(fixture.seat().getSeatId(), admin.getUserId());
        assertThat(seatRepository.findById(fixture.seat().getSeatId()).orElseThrow().getSeatStatus())
                .isEqualTo(SeatStatus.ACTIVE);
    }

    @Test
    @DisplayName("3. Reactivation is strictly non-cascading")
    void reactivationIsStrictlyNonCascading() {
        User activeHost = createHost(UserAccountStatus.ACTIVE);
        User admin = createAdmin();
        InactiveHierarchy fixture = createInactiveHierarchy(activeHost.getUserId());

        // Reactivate theatre
        theatreService.reactivateTheatre(fixture.theatre().getTheatreId(), admin.getUserId());

        // Theatre is ACTIVE, but auditorium, section, seat remain INACTIVE
        assertThat(theatreRepository.findById(fixture.theatre().getTheatreId()).orElseThrow().getTheatreStatus())
                .isEqualTo(TheatreStatus.ACTIVE);
        assertThat(auditoriumRepository.findById(fixture.auditorium().getAuditoriumId()).orElseThrow().getAuditoriumStatus())
                .isEqualTo(AuditoriumStatus.INACTIVE);
        assertThat(sectionRepository.findById(fixture.section().getSectionId()).orElseThrow().getSectionStatus())
                .isEqualTo(SectionStatus.INACTIVE);
        assertThat(seatRepository.findById(fixture.seat().getSeatId()).orElseThrow().getSeatStatus())
                .isEqualTo(SeatStatus.INACTIVE);
    }

    @Test
    @DisplayName("4. Non-admin / unauthorized callers receive 403 Forbidden on reactivate and restore endpoints")
    void nonAdminCannotReactivateEndpoints() throws Exception {
        User activeHost = createHost(UserAccountStatus.ACTIVE);
        User otherHost = createHost(UserAccountStatus.ACTIVE);
        User customer = createCustomer();
        User admin = createAdmin();
        InactiveHierarchy fixture = createInactiveHierarchy(activeHost.getUserId());

        Long tid = fixture.theatre().getTheatreId();
        Long aid = fixture.auditorium().getAuditoriumId();
        Long secId = fixture.section().getSectionId();
        Long sid = fixture.seat().getSeatId();

        // Customer forbidden on reactivate
        mockMvc.perform(post("/api/theatres/{theatreId}/reactivate", tid).with(customerAuth(customer.getUserId())))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/auditoriums/{auditoriumId}/reactivate", aid).with(customerAuth(customer.getUserId())))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/sections/{sectionId}/reactivate", secId).with(customerAuth(customer.getUserId())))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/seats/{seatId}/reactivate", sid).with(customerAuth(customer.getUserId())))
                .andExpect(status().isForbidden());

        // Other host (non-owner) forbidden on reactivate
        mockMvc.perform(post("/api/theatres/{theatreId}/reactivate", tid).with(hostAuth(otherHost.getUserId())))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/auditoriums/{auditoriumId}/reactivate", aid).with(hostAuth(otherHost.getUserId())))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/sections/{sectionId}/reactivate", secId).with(hostAuth(otherHost.getUserId())))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/seats/{seatId}/reactivate", sid).with(hostAuth(otherHost.getUserId())))
                .andExpect(status().isForbidden());

        // Host forbidden on restore (admin-only operation)
        mockMvc.perform(post("/api/theatres/{theatreId}/restore", tid).with(hostAuth(activeHost.getUserId())))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/auditoriums/{auditoriumId}/restore", aid).with(hostAuth(activeHost.getUserId())))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/sections/{sectionId}/restore", secId).with(hostAuth(activeHost.getUserId())))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/seats/{seatId}/restore", sid).with(hostAuth(activeHost.getUserId())))
                .andExpect(status().isForbidden());

        // Admin succeeds for theatre reactivation
        mockMvc.perform(post("/api/theatres/{theatreId}/reactivate", tid).with(adminAuth(admin.getUserId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.theatreStatus").value("ACTIVE"));
    }
}
