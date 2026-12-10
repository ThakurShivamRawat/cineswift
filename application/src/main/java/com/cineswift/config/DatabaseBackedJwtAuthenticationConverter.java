package com.cineswift.config;

import com.cineswift.user.api.dto.UserSecurityProfile;
import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
@Slf4j
public class DatabaseBackedJwtAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private final UserService userService;

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        String subject = jwt.getSubject();
        if (subject == null || subject.isBlank()) {
            throw new OAuth2AuthenticationException(new OAuth2Error("invalid_token", "JWT subject is missing", null));
        }

        Long userId;
        try {
            userId = Long.valueOf(subject);
        } catch (NumberFormatException ex) {
            throw new OAuth2AuthenticationException(new OAuth2Error("invalid_token", "Invalid JWT subject format", null));
        }

        UserSecurityProfile securityProfile = userService.getUserSecurityProfile(userId);
        if (securityProfile == null) {
            log.warn("JWT rejected: user account {} does not exist in database", userId);
            throw new OAuth2AuthenticationException(new OAuth2Error("invalid_token", "User account not found", null));
        }

        if (securityProfile.accountStatus() != UserAccountStatus.ACTIVE) {
            log.warn("JWT rejected: user account {} is {}", userId, securityProfile.accountStatus());
            throw new OAuth2AuthenticationException(new OAuth2Error("invalid_token", "User account is " + securityProfile.accountStatus(), null));
        }

        Object authVersionClaim = jwt.getClaim("authVersion");
        if (authVersionClaim == null) {
            authVersionClaim = jwt.getClaim("auth_version");
        }
        if (authVersionClaim == null) {
            log.warn("JWT rejected: authentication version claim is missing for user {}", userId);
            throw new OAuth2AuthenticationException(new OAuth2Error("invalid_token", "Authentication version claim is missing", null));
        }

        int tokenAuthVersion;
        if (authVersionClaim instanceof Number num) {
            tokenAuthVersion = num.intValue();
        } else {
            try {
                tokenAuthVersion = Integer.parseInt(authVersionClaim.toString().trim());
            } catch (NumberFormatException ex) {
                log.warn("JWT rejected: invalid authentication version claim format for user {}", userId);
                throw new OAuth2AuthenticationException(new OAuth2Error("invalid_token", "Invalid authentication version claim format", null));
            }
        }

        int dbAuthVersion = securityProfile.authVersion() != null ? securityProfile.authVersion() : 0;
        if (tokenAuthVersion != dbAuthVersion) {
            log.warn("JWT rejected: token authentication version {} does not match database version {} for user {}",
                    tokenAuthVersion, dbAuthVersion, userId);
            throw new OAuth2AuthenticationException(new OAuth2Error("invalid_token", "Authentication version mismatch", null));
        }

        String authoritativeRole = securityProfile.role().name();
        String authoritativeEmail = securityProfile.email();

        Collection<GrantedAuthority> authorities = List.of(
                new SimpleGrantedAuthority("ROLE_" + authoritativeRole)
        );

        Map<String, Object> updatedClaims = new HashMap<>(jwt.getClaims());
        updatedClaims.put("role", authoritativeRole);
        updatedClaims.put("email", authoritativeEmail);
        updatedClaims.put("authVersion", dbAuthVersion);

        Jwt authoritativeJwt = new Jwt(
                jwt.getTokenValue(),
                jwt.getIssuedAt(),
                jwt.getExpiresAt(),
                jwt.getHeaders(),
                updatedClaims
        );

        return new JwtAuthenticationToken(authoritativeJwt, authorities, authoritativeJwt.getSubject());
    }
}

