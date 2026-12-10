package com.cineswift.payment;

import com.cineswift.payment.api.dto.PaymentResponse;
import com.cineswift.payment.api.dto.SimulatePaymentRequest;
import com.cineswift.payment.api.model.PaymentOutcome;
import com.cineswift.payment.api.model.PaymentStatus;
import com.cineswift.payment.api.service.PaymentService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class MockPaymentSimulationControllerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PaymentService paymentService;

    private PaymentResponse mockResponse(Long paymentId) {
        return PaymentResponse.builder()
                .paymentId(paymentId)
                .bookingId(200L)
                .userId(10L)
                .amount(new BigDecimal("500.00"))
                .currency("INR")
                .status(PaymentStatus.SUCCEEDED)
                .appliedToBooking(true)
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();
    }

    @Test
    @DisplayName("1. Authenticated ADMIN JWT results in isAdmin = true and subject user ID passed to service")
    void simulatePayment_adminJwt_propagatesIsAdminTrue() throws Exception {
        Long paymentId = 15L;
        when(paymentService.simulatePaymentOutcome(eq(paymentId), any(SimulatePaymentRequest.class), eq(101L), eq(true)))
                .thenReturn(mockResponse(paymentId));

        mockMvc.perform(post("/api/payments/{paymentId}/simulate", paymentId)
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))
                                .jwt(j -> j.subject("101").claim("role", "ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"outcome\":\"SUCCESS\"}"))
                .andExpect(status().isOk());

        ArgumentCaptor<Boolean> adminCaptor = ArgumentCaptor.forClass(Boolean.class);
        ArgumentCaptor<Long> userCaptor = ArgumentCaptor.forClass(Long.class);
        verify(paymentService).simulatePaymentOutcome(eq(paymentId), any(SimulatePaymentRequest.class), userCaptor.capture(), adminCaptor.capture());

        assertThat(adminCaptor.getValue()).isTrue();
        assertThat(userCaptor.getValue()).isEqualTo(101L);
    }

    @Test
    @DisplayName("2. Authenticated CUSTOMER JWT results in isAdmin = false and subject user ID passed to service")
    void simulatePayment_customerJwt_propagatesIsAdminFalse() throws Exception {
        Long paymentId = 16L;
        when(paymentService.simulatePaymentOutcome(eq(paymentId), any(SimulatePaymentRequest.class), eq(202L), eq(false)))
                .thenReturn(mockResponse(paymentId));

        mockMvc.perform(post("/api/payments/{paymentId}/simulate", paymentId)
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                                .jwt(j -> j.subject("202").claim("role", "CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"outcome\":\"SUCCESS\"}"))
                .andExpect(status().isOk());

        ArgumentCaptor<Boolean> adminCaptor = ArgumentCaptor.forClass(Boolean.class);
        ArgumentCaptor<Long> userCaptor = ArgumentCaptor.forClass(Long.class);
        verify(paymentService).simulatePaymentOutcome(eq(paymentId), any(SimulatePaymentRequest.class), userCaptor.capture(), adminCaptor.capture());

        assertThat(adminCaptor.getValue()).isFalse();
        assertThat(userCaptor.getValue()).isEqualTo(202L);
    }

    @Test
    @DisplayName("3. Authenticated HOST JWT is forbidden from simulating payment (returns 403)")
    void simulatePayment_hostJwt_returns403() throws Exception {
        Long paymentId = 17L;

        mockMvc.perform(post("/api/payments/{paymentId}/simulate", paymentId)
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_HOST"))
                                .jwt(j -> j.subject("303").claim("role", "HOST")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"outcome\":\"SUCCESS\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("4. Client cannot override authenticated role or user ID via request payload")
    void simulatePayment_clientPayloadCannotOverrideJwt() throws Exception {
        Long paymentId = 18L;
        when(paymentService.simulatePaymentOutcome(eq(paymentId), any(SimulatePaymentRequest.class), eq(404L), eq(false)))
                .thenReturn(mockResponse(paymentId));

        // Client attempts to pass isAdmin = true and userId = 999 inside JSON
        String maliciousPayload = "{\"outcome\":\"SUCCESS\", \"isAdmin\":true, \"role\":\"ADMIN\", \"userId\":999}";

        mockMvc.perform(post("/api/payments/{paymentId}/simulate", paymentId)
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                                .jwt(j -> j.subject("404").claim("role", "CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(maliciousPayload))
                .andExpect(status().isOk());

        ArgumentCaptor<Boolean> adminCaptor = ArgumentCaptor.forClass(Boolean.class);
        ArgumentCaptor<Long> userCaptor = ArgumentCaptor.forClass(Long.class);
        verify(paymentService).simulatePaymentOutcome(eq(paymentId), any(SimulatePaymentRequest.class), userCaptor.capture(), adminCaptor.capture());

        assertThat(adminCaptor.getValue()).isFalse();
        assertThat(userCaptor.getValue()).isEqualTo(404L);
    }

    @Test
    @DisplayName("5. Unauthenticated request to payment simulation returns 401 Unauthorized")
    void simulatePayment_unauthenticated_returns401() throws Exception {
        mockMvc.perform(post("/api/payments/19/simulate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"outcome\":\"SUCCESS\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("6. Role not in CUSTOMER, HOST, ADMIN returns 403 Forbidden")
    void simulatePayment_unauthorizedRole_returns403() throws Exception {
        mockMvc.perform(post("/api/payments/20/simulate")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_GUEST"))
                                .jwt(j -> j.subject("505").claim("role", "GUEST")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"outcome\":\"SUCCESS\"}"))
                .andExpect(status().isForbidden());
    }
}
