package com.cineswift.theatre;

import com.cineswift.test.util.TestFixtureRegistry;
import com.cineswift.theatre.api.model.TheatreStatus;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class TheatreIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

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

    private Long extractId(String response, String field) {
        Matcher m = Pattern.compile("\"" + field + "\"\\s*:\\s*(\\d+)").matcher(response);
        if (m.find()) {
            return Long.parseLong(m.group(1));
        }
        throw new IllegalStateException("Field " + field + " not found in: " + response);
    }

    private User createHostUser() {
        String email = "host_" + UUID.randomUUID().toString().substring(0, 8) + "@theatretest.com";
        User user = userRepository.save(User.builder()
                .userFullName("Host User")
                .userDob(LocalDate.of(1990, 1, 1))
                .userEmail(email)
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.HOST)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        if (registry != null) {
            registry.registerUser(user.getUserId());
        }
        return user;
    }

    private User createCustomerUser() {
        String email = "cust_" + UUID.randomUUID().toString().substring(0, 8) + "@theatretest.com";
        User user = userRepository.save(User.builder()
                .userFullName("Customer User")
                .userDob(LocalDate.of(1995, 5, 20))
                .userEmail(email)
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        if (registry != null) {
            registry.registerUser(user.getUserId());
        }
        return user;
    }

    private org.springframework.test.web.servlet.request.RequestPostProcessor hostAuth(Long userId) {
        return jwt()
                .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_HOST"))
                .jwt(j -> j.subject(userId.toString()).claim("role", "HOST"));
    }

    private org.springframework.test.web.servlet.request.RequestPostProcessor customerAuth(Long userId) {
        return jwt()
                .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_CUSTOMER"))
                .jwt(j -> j.subject(userId.toString()).claim("role", "CUSTOMER"));
    }

    private User createAdminUser() {
        String email = "admin_" + UUID.randomUUID().toString().substring(0, 8) + "@theatretest.com";
        User user = userRepository.save(User.builder()
                .userFullName("Admin User")
                .userDob(LocalDate.of(1985, 1, 1))
                .userEmail(email)
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.ADMIN)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        if (registry != null) {
            registry.registerUser(user.getUserId());
        }
        return user;
    }

    private org.springframework.test.web.servlet.request.RequestPostProcessor adminAuth(Long userId) {
        return jwt()
                .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ADMIN"))
                .jwt(j -> j.subject(userId.toString()).claim("role", "ADMIN"));
    }

    @Test
    @DisplayName("Complete Theatre hierarchy lifecycle via REST APIs")
    void theatreHierarchyLifecycle() throws Exception {
        User host = createHostUser();
        User customer = createCustomerUser();
        User admin = createAdminUser();

        String theatreName = "PVR Forum " + UUID.randomUUID().toString().substring(0, 6);
        String theatrePayload = String.format("""
                {
                    "theatreName": "%s",
                    "theatreLatitude": 12.9352,
                    "theatreLongitude": 77.6245,
                    "addressLine": "Hosur Road",
                    "locality": "Koramangala",
                    "city": "Bangalore",
                    "state": "Karnataka",
                    "pincode": "560095"
                }
                """, theatreName);

        // 1. Create Theatre as HOST
        MvcResult theatreResult = mockMvc.perform(post("/api/theatres")
                        .with(hostAuth(host.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(theatrePayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.theatreId").isNumber())
                .andExpect(jsonPath("$.ownerUserId").value(host.getUserId()))
                .andReturn();

        Long theatreId = extractId(theatreResult.getResponse().getContentAsString(), "theatreId");
        registry.registerTheatre(theatreId);

        // 2. Query Theatre as CUSTOMER (public view)
        mockMvc.perform(get("/api/theatres/" + theatreId)
                        .with(customerAuth(customer.getUserId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.theatreId").value(theatreId))
                .andExpect(jsonPath("$.city").value("Bangalore"));

        // 3. Update Theatre as HOST
        String updatePayload = String.format("""
                {
                    "theatreName": "%s Updated",
                    "theatreLatitude": 12.9352,
                    "theatreLongitude": 77.6245,
                    "addressLine": "Hosur Road",
                    "locality": "Koramangala",
                    "city": "Bangalore",
                    "state": "Karnataka",
                    "pincode": "560095",
                    "theatreStatus": "ACTIVE"
                }
                """, theatreName);

        mockMvc.perform(put("/api/theatres/" + theatreId)
                        .with(hostAuth(host.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updatePayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.theatreName").value(theatreName + " Updated"));

        // 4. Create Auditorium
        String audPayload = """
                {
                    "auditoriumName": "Audi 1",
                    "rows": 10,
                    "columns": 12
                }
                """;

        MvcResult audResult = mockMvc.perform(post("/api/theatres/" + theatreId + "/auditoriums")
                        .with(hostAuth(host.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(audPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.auditoriumId").isNumber())
                .andReturn();

        Long auditoriumId = extractId(audResult.getResponse().getContentAsString(), "auditoriumId");
        registry.registerAuditorium(auditoriumId);

        // 5. Create Section
        String secPayload = """
                {
                    "sectionName": "Executive"
                }
                """;

        MvcResult secResult = mockMvc.perform(post("/api/auditoriums/" + auditoriumId + "/sections")
                        .with(hostAuth(host.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(secPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sectionId").isNumber())
                .andReturn();

        Long sectionId = extractId(secResult.getResponse().getContentAsString(), "sectionId");
        registry.registerSection(sectionId);

        // 6. Create Seat
        String seatPayload = """
                {
                    "rowName": "A",
                    "seatPosition": 1,
                    "gridRow": 0,
                    "gridCol": 0
                }
                """;

        MvcResult seatResult = mockMvc.perform(post("/api/sections/" + sectionId + "/seats")
                        .with(hostAuth(host.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(seatPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.seatId").isNumber())
                .andExpect(jsonPath("$.rowName").value("A"))
                .andReturn();

        Long seatId = extractId(seatResult.getResponse().getContentAsString(), "seatId");
        registry.registerSeat(seatId);

        // 7. Delete Seat (Forbidden for host, permitted for admin)
        mockMvc.perform(delete("/api/seats/" + seatId)
                        .with(hostAuth(host.getUserId())))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/seats/" + seatId)
                        .with(adminAuth(admin.getUserId())))
                .andExpect(status().isNoContent());

        // 8. Delete Section (Forbidden for host, permitted for admin)
        mockMvc.perform(delete("/api/sections/" + sectionId)
                        .with(hostAuth(host.getUserId())))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/sections/" + sectionId)
                        .with(adminAuth(admin.getUserId())))
                .andExpect(status().isNoContent());

        // 9. Delete Auditorium
        mockMvc.perform(delete("/api/auditoriums/" + auditoriumId)
                        .with(hostAuth(host.getUserId())))
                .andExpect(status().isNoContent());

        // 10. Deactivate Theatre
        mockMvc.perform(delete("/api/theatres/" + theatreId)
                        .with(hostAuth(host.getUserId())))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("Customer attempting to create theatre receives 403 Forbidden")
    void customerCannotCreateTheatre() throws Exception {
        User customer = createCustomerUser();
        String payload = """
                {
                    "theatreName": "Unauthorized Cinema",
                    "theatreLatitude": 12.9,
                    "theatreLongitude": 77.6,
                    "addressLine": "Test",
                    "locality": "Test",
                    "city": "Test",
                    "state": "Test",
                    "pincode": "123456"
                }
                """;

        mockMvc.perform(post("/api/theatres")
                        .with(customerAuth(customer.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("updateAuditorium enforces 0-based coordinate off-by-one shrink boundaries")
    void updateAuditoriumOffByOneShrinkBoundaries() throws Exception {
        User host = createHostUser();

        // 1. Create Theatre
        String theatrePayload = String.format("""
                {
                    "theatreName": "Audi Resize Test %s",
                    "theatreLatitude": 12.9,
                    "theatreLongitude": 77.6,
                    "addressLine": "Test",
                    "locality": "Test",
                    "city": "Test",
                    "state": "Test",
                    "pincode": "123456"
                }
                """, UUID.randomUUID().toString().substring(0, 6));

        MvcResult thRes = mockMvc.perform(post("/api/theatres")
                        .with(hostAuth(host.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(theatrePayload))
                .andExpect(status().isCreated())
                .andReturn();
        Long theatreId = extractId(thRes.getResponse().getContentAsString(), "theatreId");
        registry.registerTheatre(theatreId);

        // 2. Create Auditorium 10x10
        String audPayload = """
                {
                    "auditoriumName": "Resize Screen",
                    "rows": 10,
                    "columns": 10
                }
                """;
        MvcResult audRes = mockMvc.perform(post("/api/theatres/" + theatreId + "/auditoriums")
                        .with(hostAuth(host.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(audPayload))
                .andExpect(status().isCreated())
                .andReturn();
        Long audId = extractId(audRes.getResponse().getContentAsString(), "auditoriumId");
        registry.registerAuditorium(audId);

        // 3. Create Section
        String secPayload = """
                {"sectionName": "Standard"}
                """;
        MvcResult secRes = mockMvc.perform(post("/api/auditoriums/" + audId + "/sections")
                        .with(hostAuth(host.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(secPayload))
                .andExpect(status().isCreated())
                .andReturn();
        Long secId = extractId(secRes.getResponse().getContentAsString(), "sectionId");
        registry.registerSection(secId);

        // 4. Create Seat at gridRow=5, gridCol=5
        String seatPayload = """
                {
                    "rowName": "F",
                    "seatPosition": 6,
                    "gridRow": 5,
                    "gridCol": 5
                }
                """;
        mockMvc.perform(post("/api/sections/" + secId + "/seats")
                        .with(hostAuth(host.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(seatPayload))
                .andExpect(status().isCreated());

        // 5. Attempt shrink to rows=5 (where seat at gridRow=5 >= 5 violates boundary) -> 409 Conflict
        String invalidShrink = """
                {
                    "auditoriumName": "Resize Screen",
                    "rows": 5,
                    "columns": 10
                }
                """;
        mockMvc.perform(put("/api/auditoriums/" + audId)
                        .with(hostAuth(host.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidShrink))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("existing seats exceed new boundaries")));

        // 6. Valid shrink to rows=6, cols=6 (where gridRow=5 < 6 and gridCol=5 < 6) -> 200 OK
        String validShrink = """
                {
                    "auditoriumName": "Resize Screen",
                    "rows": 6,
                    "columns": 6
                }
                """;
        mockMvc.perform(put("/api/auditoriums/" + audId)
                        .with(hostAuth(host.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validShrink))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows").value(6))
                .andExpect(jsonPath("$.columns").value(6));
    }

    @Test
    @DisplayName("Admin transfers theatre ownership; Host cannot transfer; previous owner loses access; children preserved")
    void ownershipTransferLifecycleViaRestApi() throws Exception {
        User hostA = createHostUser();
        User hostB = createHostUser();
        User customer = createCustomerUser();
        User admin = createAdminUser();

        // 1. Host A creates theatre
        String theatrePayload = String.format("""
                {
                    "theatreName": "PVR Heritage %s",
                    "theatreLatitude": 12.9352,
                    "theatreLongitude": 77.6245,
                    "addressLine": "Residency Road",
                    "locality": "Shanthala Nagar",
                    "city": "Bangalore",
                    "state": "Karnataka",
                    "pincode": "560025"
                }
                """, UUID.randomUUID().toString().substring(0, 6));

        MvcResult thRes = mockMvc.perform(post("/api/theatres")
                        .with(hostAuth(hostA.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(theatrePayload))
                .andExpect(status().isCreated())
                .andReturn();
        Long theatreId = extractId(thRes.getResponse().getContentAsString(), "theatreId");
        registry.registerTheatre(theatreId);

        // 2. Create child auditorium under theatre
        String audPayload = """
                {"auditoriumName": "Screen Gold", "rows": 10, "columns": 10}
                """;
        MvcResult audRes = mockMvc.perform(post("/api/theatres/" + theatreId + "/auditoriums")
                        .with(hostAuth(hostA.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(audPayload))
                .andExpect(status().isCreated())
                .andReturn();
        Long audId = extractId(audRes.getResponse().getContentAsString(), "auditoriumId");
        registry.registerAuditorium(audId);

        // 3. Host A attempts to transfer ownership to Host B -> 403 Forbidden
        String hostTransferPayload = String.format("""
                {
                    "theatreName": "PVR Heritage Transfer Attempt",
                    "theatreLatitude": 12.9352,
                    "theatreLongitude": 77.6245,
                    "addressLine": "Residency Road",
                    "locality": "Shanthala Nagar",
                    "city": "Bangalore",
                    "state": "Karnataka",
                    "pincode": "560025",
                    "theatreStatus": "ACTIVE",
                    "ownerUserId": %d
                }
                """, hostB.getUserId());

        mockMvc.perform(put("/api/theatres/" + theatreId)
                        .with(hostAuth(hostA.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(hostTransferPayload))
                .andExpect(status().isForbidden());

        // 4. Admin attempts to transfer ownership to Customer -> 409 Conflict
        String adminTransferToCustPayload = String.format("""
                {
                    "theatreName": "PVR Heritage Transfer",
                    "theatreLatitude": 12.9352,
                    "theatreLongitude": 77.6245,
                    "addressLine": "Residency Road",
                    "locality": "Shanthala Nagar",
                    "city": "Bangalore",
                    "state": "Karnataka",
                    "pincode": "560025",
                    "theatreStatus": "ACTIVE",
                    "ownerUserId": %d
                }
                """, customer.getUserId());

        mockMvc.perform(put("/api/theatres/" + theatreId)
                        .with(adminAuth(admin.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(adminTransferToCustPayload))
                .andExpect(status().isConflict());

        // 5. Admin successfully transfers ownership to Host B -> 200 OK
        String adminTransferToHostBPayload = String.format("""
                {
                    "theatreName": "PVR Heritage",
                    "theatreLatitude": 12.9352,
                    "theatreLongitude": 77.6245,
                    "addressLine": "Residency Road",
                    "locality": "Shanthala Nagar",
                    "city": "Bangalore",
                    "state": "Karnataka",
                    "pincode": "560025",
                    "theatreStatus": "ACTIVE",
                    "ownerUserId": %d
                }
                """, hostB.getUserId());

        mockMvc.perform(put("/api/theatres/" + theatreId)
                        .with(adminAuth(admin.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(adminTransferToHostBPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ownerUserId").value(hostB.getUserId()))
                .andExpect(jsonPath("$.theatreStatus").value("ACTIVE"));

        // 6. Host A loses management access: Host A attempting to add an auditorium fails with 403 Forbidden
        String aud2Payload = """
                {"auditoriumName": "Screen Silver", "rows": 8, "columns": 8}
                """;
        mockMvc.perform(post("/api/theatres/" + theatreId + "/auditoriums")
                        .with(hostAuth(hostA.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(aud2Payload))
                .andExpect(status().isForbidden());

        // 7. Host B gains management access: Host B successfully adds an auditorium
        MvcResult aud2Res = mockMvc.perform(post("/api/theatres/" + theatreId + "/auditoriums")
                        .with(hostAuth(hostB.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(aud2Payload))
                .andExpect(status().isCreated())
                .andReturn();
        Long aud2Id = extractId(aud2Res.getResponse().getContentAsString(), "auditoriumId");
        registry.registerAuditorium(aud2Id);

        // 8. Child auditorium from Host A era is still attached to the theatre and accessible to Host B
        mockMvc.perform(get("/api/auditoriums/" + audId)
                        .with(hostAuth(hostB.getUserId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.auditoriumId").value(audId))
                .andExpect(jsonPath("$.theatreId").value(theatreId));
    }
}
