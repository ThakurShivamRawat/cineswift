package com.cineswift.config;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import org.springframework.core.env.Environment;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;

@Configuration
public class JwtConfig {

    private static final String DEFAULT_SECRET = "9496cb777fc4c8ef3c575437c7bce8047c57e5600228302bfbbcebb1f0a4ed9a";
    private static final Set<String> FORBIDDEN_PROD_SECRETS = Set.of(
            DEFAULT_SECRET, "changeme", "secret", "adminsecret123!", "changeme123!", "postgres", "default-secret"
    );

    @Bean
    public SecretKey jwtSecretKey(@Value("${cineswift.jwt.secret}") String secret, Environment environment) {
        boolean isProd = Arrays.stream(environment.getActiveProfiles())
                .anyMatch(p -> p.equalsIgnoreCase("prod") || p.equalsIgnoreCase("production"));
        if (secret == null || secret.isBlank()) {
            if (isProd) {
                throw new IllegalStateException("FATAL: Default insecure JWT secret detected in production profile! Configure a secure JWT_SECRET.");
            }
            throw new IllegalArgumentException("Configured JWT secret must not be blank");
        }
        String normalized = secret.trim();
        if (isProd && (FORBIDDEN_PROD_SECRETS.contains(normalized.toLowerCase(Locale.ROOT))
                || normalized.chars().distinct().count() < 8)) {
            throw new IllegalStateException("FATAL: Default insecure JWT secret detected in production profile! Configure a secure JWT_SECRET.");
        }

        byte[] keyBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < 32) {
            throw new IllegalArgumentException("Configured JWT secret must be at least 256 bits (32 bytes)");
        }
        return new SecretKeySpec(keyBytes, "HmacSHA256");
    }

    @Bean
    public JwtEncoder jwtEncoder(SecretKey jwtSecretKey) {
        JWKSource<SecurityContext> jwkSource = new ImmutableSecret<>(jwtSecretKey);
        return new NimbusJwtEncoder(jwkSource);
    }

    @Bean
    public JwtDecoder jwtDecoder(SecretKey jwtSecretKey, @Value("${cineswift.jwt.issuer:cineswift}") String issuer) {
        NimbusJwtDecoder jwtDecoder = NimbusJwtDecoder.withSecretKey(jwtSecretKey)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();

        OAuth2TokenValidator<Jwt> defaultWithIssuer = JwtValidators.createDefaultWithIssuer(issuer);
        jwtDecoder.setJwtValidator(defaultWithIssuer);

        return jwtDecoder;
    }
}

