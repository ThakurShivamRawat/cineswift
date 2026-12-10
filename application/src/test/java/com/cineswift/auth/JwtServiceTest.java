package com.cineswift.auth;

import com.cineswift.auth.internal.security.JwtService;
import com.cineswift.user.api.auth.AuthenticatedUser;
import com.cineswift.user.api.model.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JwtServiceTest {

    @Mock
    private JwtEncoder jwtEncoder;

    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        jwtService = new JwtService(jwtEncoder);
        ReflectionTestUtils.setField(jwtService, "issuer", "cineswift-test");
        ReflectionTestUtils.setField(jwtService, "expirationSeconds", 3600L);
    }

    @Test
    @DisplayName("generateToken encodes JWT with subject, email, role, issuer and expiry")
    void generateTokenEncodesClaims() {
        AuthenticatedUser user = mock(AuthenticatedUser.class);
        when(user.getUserId()).thenReturn(42L);
        when(user.getUserEmail()).thenReturn("user@example.com");
        when(user.getUserRole()).thenReturn(UserRole.CUSTOMER);
        when(user.getAuthVersion()).thenReturn(3);

        Jwt mockJwt = mock(Jwt.class);
        when(mockJwt.getTokenValue()).thenReturn("mocked.jwt.token");
        when(jwtEncoder.encode(any(JwtEncoderParameters.class))).thenReturn(mockJwt);

        String token = jwtService.generateToken(user);

        assertThat(token).isEqualTo("mocked.jwt.token");

        ArgumentCaptor<JwtEncoderParameters> captor = ArgumentCaptor.forClass(JwtEncoderParameters.class);
        verify(jwtEncoder).encode(captor.capture());

        JwtEncoderParameters parameters = captor.getValue();
        assertThat(parameters.getClaims().getClaimAsString("iss")).isEqualTo("cineswift-test");
        assertThat(parameters.getClaims().getSubject()).isEqualTo("42");
        assertThat(parameters.getClaims().getClaimAsString("email")).isEqualTo("user@example.com");
        assertThat(parameters.getClaims().getClaimAsString("role")).isEqualTo("CUSTOMER");
        assertThat((Object) parameters.getClaims().getClaim("authVersion")).isEqualTo(3);
        assertThat(parameters.getClaims().getExpiresAt()).isAfter(Instant.now());
    }

    @Test
    @DisplayName("getExpirationSeconds returns configured duration")
    void getExpirationSecondsReturnsConfiguredValue() {
        assertThat(jwtService.getExpirationSeconds()).isEqualTo(3600L);
    }
}

