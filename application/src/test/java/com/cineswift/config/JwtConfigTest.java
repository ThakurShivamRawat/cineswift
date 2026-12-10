package com.cineswift.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;

import javax.crypto.SecretKey;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtConfigTest {

    private JwtConfig jwtConfig;
    private MockEnvironment environment;

    private static final String VALID_SECRET = "9496cb777fc4c8ef3c575437c7bce8047c57e5600228302bfbbcebb1f0a4ed9a";

    @BeforeEach
    void setUp() {
        jwtConfig = new JwtConfig();
        environment = new MockEnvironment();
    }

    @Test
    @DisplayName("jwtSecretKey returns valid HmacSHA256 key when secret is at least 32 bytes")
    void jwtSecretKey_validSecret_returnsHmacSha256Key() {
        SecretKey key = jwtConfig.jwtSecretKey(VALID_SECRET, environment);

        assertThat(key).isNotNull();
        assertThat(key.getAlgorithm()).isEqualTo("HmacSHA256");
        assertThat(key.getEncoded().length).isGreaterThanOrEqualTo(32);
    }

    @Test
    @DisplayName("jwtSecretKey throws IllegalArgumentException when secret is shorter than 32 bytes")
    void jwtSecretKey_shortSecret_throwsIllegalArgumentException() {
        String shortSecret = "too-short-secret-12345"; // 22 bytes

        assertThatThrownBy(() -> jwtConfig.jwtSecretKey(shortSecret, environment))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("must be at least 256 bits (32 bytes)");
    }

    @Test
    @DisplayName("jwtSecretKey throws IllegalStateException when default secret is used in prod profile")
    void jwtSecretKey_defaultSecretInProd_throwsIllegalStateException() {
        environment.setActiveProfiles("prod");

        assertThatThrownBy(() -> jwtConfig.jwtSecretKey(VALID_SECRET, environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("FATAL: Default insecure JWT secret detected in production profile");
    }

    @Test
    @DisplayName("jwtSecretKey succeeds with custom non-default secret in prod profile")
    void jwtSecretKey_customSecretInProd_succeeds() {
        environment.setActiveProfiles("production");
        String customSecret = "custom-production-secret-must-be-at-least-32-bytes-long!";

        SecretKey key = jwtConfig.jwtSecretKey(customSecret, environment);
        assertThat(key).isNotNull();
        assertThat(key.getAlgorithm()).isEqualTo("HmacSHA256");
    }

    @Test
    @DisplayName("jwtEncoder bean creation succeeds with valid secret key")
    void jwtEncoder_creation_succeeds() {
        SecretKey key = jwtConfig.jwtSecretKey(VALID_SECRET, environment);
        JwtEncoder encoder = jwtConfig.jwtEncoder(key);
        assertThat(encoder).isNotNull();
    }

    @Test
    @DisplayName("jwtDecoder bean creation succeeds with valid secret key and issuer")
    void jwtDecoder_creation_succeeds() {
        SecretKey key = jwtConfig.jwtSecretKey(VALID_SECRET, environment);
        JwtDecoder decoder = jwtConfig.jwtDecoder(key, "cineswift");
        assertThat(decoder).isNotNull();
    }

    @Test
    @DisplayName("jwtSecretKey rejects blank secret cleanly without leaking value")
    void jwtSecretKey_blankSecret_throwsWithoutSecretLeak() {
        assertThatThrownBy(() -> jwtConfig.jwtSecretKey("   ", environment))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("must not be blank");

        environment.setActiveProfiles("prod");
        assertThatThrownBy(() -> jwtConfig.jwtSecretKey("", environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("FATAL: Default insecure JWT secret detected in production profile");
    }

    @Test
    @DisplayName("jwtSecretKey rejects low-diversity secret in production without leaking value")
    void jwtSecretKey_lowDiversitySecretInProd_throwsWithoutSecretLeak() {
        environment.setActiveProfiles("prod");
        String weakSecret = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";

        assertThatThrownBy(() -> jwtConfig.jwtSecretKey(weakSecret, environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("FATAL: Default insecure JWT secret detected in production profile")
                .hasMessageNotContaining(weakSecret);
    }
}
