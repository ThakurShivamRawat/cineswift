package com.cineswift.auth.internal.security;

import com.cineswift.user.api.auth.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Service
@RequiredArgsConstructor
public class JwtService {

    private final JwtEncoder jwtEncoder;

    @Value("${cineswift.jwt.issuer:cineswift}")
    private String issuer;

    @Value("${cineswift.jwt.expiration-seconds:86400}")
    private long expirationSeconds;

    public String generateToken(AuthenticatedUser user) {
        return generateToken(user.getUserId(), user.getUserEmail(), user.getUserRole().name(), user.getAuthVersion());
    }

    private String generateToken(Long userId, String email, String role, Integer authVersion) {
        Instant now = Instant.now();
        Instant expiresAt = now.plusSeconds(expirationSeconds);

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .issuedAt(now)
                .expiresAt(expiresAt)
                .subject(String.valueOf(userId))
                .claim("email", email)
                .claim("role", role)
                .claim("authVersion", authVersion != null ? authVersion : 0)
                .build();

        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        JwtEncoderParameters parameters = JwtEncoderParameters.from(header, claims);

        return jwtEncoder.encode(parameters).getTokenValue();
    }

    public long getExpirationSeconds() {
        return expirationSeconds;
    }
}
