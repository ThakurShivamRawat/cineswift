package com.cineswift.config;

import com.cineswift.user.api.dto.UserSecurityProfile;
import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
import com.cineswift.user.api.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DatabaseBackedJwtAuthenticationConverterTest {

    @Mock
    private UserService userService;

    @InjectMocks
    private DatabaseBackedJwtAuthenticationConverter converter;

    private Jwt createJwt(String subject, Map<String, Object> claims) {
        return new Jwt(
                "token-value",
                Instant.now(),
                Instant.now().plusSeconds(3600),
                Map.of("alg", "HS256"),
                claims
        );
    }

    @Test
    @DisplayName("Convert succeeds when claims match and authVersion matches database")
    void convert_MatchingAuthVersion_Succeeds() {
        Jwt jwt = createJwt("101", Map.of(
                "sub", "101",
                "email", "user@example.com",
                "role", "CUSTOMER",
                "authVersion", 2
        ));

        when(userService.getUserSecurityProfile(101L))
                .thenReturn(new UserSecurityProfile(101L, "user@example.com", UserRole.CUSTOMER, UserAccountStatus.ACTIVE, 2));

        AbstractAuthenticationToken token = converter.convert(jwt);

        assertThat(token).isNotNull();
        assertThat(token.isAuthenticated()).isTrue();
        assertThat(token.getAuthorities()).extracting("authority").containsExactly("ROLE_CUSTOMER");
        Jwt authoritativeJwt = (Jwt) token.getPrincipal();
        assertThat(authoritativeJwt.getClaimAsString("email")).isEqualTo("user@example.com");
        assertThat(authoritativeJwt.getClaimAsString("role")).isEqualTo("CUSTOMER");
        assertThat((Object) authoritativeJwt.getClaim("authVersion")).isEqualTo(2);
    }

    @Test
    @DisplayName("Convert succeeds with snake_case auth_version claim")
    void convert_SnakeCaseAuthVersion_Succeeds() {
        Jwt jwt = createJwt("101", Map.of(
                "sub", "101",
                "email", "user@example.com",
                "role", "CUSTOMER",
                "auth_version", 0
        ));

        when(userService.getUserSecurityProfile(101L))
                .thenReturn(new UserSecurityProfile(101L, "user@example.com", UserRole.CUSTOMER, UserAccountStatus.ACTIVE, 0));

        AbstractAuthenticationToken token = converter.convert(jwt);
        assertThat(token).isNotNull();
    }

    @Test
    @DisplayName("Convert rejects token when authVersion differs from database")
    void convert_MismatchedAuthVersion_ThrowsException() {
        Jwt jwt = createJwt("101", Map.of(
                "sub", "101",
                "email", "user@example.com",
                "role", "CUSTOMER",
                "authVersion", 1
        ));

        when(userService.getUserSecurityProfile(101L))
                .thenReturn(new UserSecurityProfile(101L, "user@example.com", UserRole.CUSTOMER, UserAccountStatus.ACTIVE, 2));

        assertThatThrownBy(() -> converter.convert(jwt))
                .isInstanceOf(OAuth2AuthenticationException.class)
                .hasMessageContaining("Authentication version mismatch");
    }

    @Test
    @DisplayName("Convert rejects token when authVersion claim is missing")
    void convert_MissingAuthVersionClaim_ThrowsException() {
        Jwt jwt = createJwt("101", Map.of(
                "sub", "101",
                "email", "user@example.com",
                "role", "CUSTOMER"
        ));

        when(userService.getUserSecurityProfile(101L))
                .thenReturn(new UserSecurityProfile(101L, "user@example.com", UserRole.CUSTOMER, UserAccountStatus.ACTIVE, 0));

        assertThatThrownBy(() -> converter.convert(jwt))
                .isInstanceOf(OAuth2AuthenticationException.class)
                .hasMessageContaining("Authentication version claim is missing");
    }

    @Test
    @DisplayName("Convert rejects token when authVersion claim has invalid format")
    void convert_InvalidAuthVersionFormat_ThrowsException() {
        Jwt jwt = createJwt("101", Map.of(
                "sub", "101",
                "email", "user@example.com",
                "role", "CUSTOMER",
                "authVersion", "not-a-number"
        ));

        when(userService.getUserSecurityProfile(101L))
                .thenReturn(new UserSecurityProfile(101L, "user@example.com", UserRole.CUSTOMER, UserAccountStatus.ACTIVE, 0));

        assertThatThrownBy(() -> converter.convert(jwt))
                .isInstanceOf(OAuth2AuthenticationException.class)
                .hasMessageContaining("Invalid authentication version claim format");
    }

    @Test
    @DisplayName("Convert rejects token when account is not active")
    void convert_InactiveAccount_ThrowsException() {
        Jwt jwt = createJwt("102", Map.of(
                "sub", "102",
                "email", "suspended@example.com",
                "role", "CUSTOMER",
                "authVersion", 0
        ));

        when(userService.getUserSecurityProfile(102L))
                .thenReturn(new UserSecurityProfile(102L, "suspended@example.com", UserRole.CUSTOMER, UserAccountStatus.SUSPENDED, 0));

        assertThatThrownBy(() -> converter.convert(jwt))
                .isInstanceOf(OAuth2AuthenticationException.class)
                .hasMessageContaining("User account is SUSPENDED");
    }

    @Test
    @DisplayName("Convert rejects token when user does not exist in database")
    void convert_NonExistentUser_ThrowsException() {
        Jwt jwt = createJwt("999", Map.of(
                "sub", "999",
                "email", "gone@example.com",
                "role", "CUSTOMER",
                "authVersion", 0
        ));

        when(userService.getUserSecurityProfile(999L))
                .thenReturn(null);

        assertThatThrownBy(() -> converter.convert(jwt))
                .isInstanceOf(OAuth2AuthenticationException.class)
                .hasMessageContaining("User account not found");
    }

    @Test
    @DisplayName("Convert rejects token when subject is missing or malformed")
    void convert_InvalidSubject_ThrowsException() {
        Jwt missingSubJwt = new Jwt("tok", Instant.now(), Instant.now().plusSeconds(60), Map.of("alg", "none"), Map.of("foo", "bar"));
        assertThatThrownBy(() -> converter.convert(missingSubJwt))
                .isInstanceOf(OAuth2AuthenticationException.class)
                .hasMessageContaining("JWT subject is missing");

        Jwt malformedSubJwt = createJwt("abc", Map.of("sub", "abc"));
        assertThatThrownBy(() -> converter.convert(malformedSubJwt))
                .isInstanceOf(OAuth2AuthenticationException.class)
                .hasMessageContaining("Invalid JWT subject format");
    }
}
