package com.cineswift.user.internal.service;

import com.cineswift.user.api.auth.AuthenticatedUser;
import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.Collection;
import java.util.List;

public record UserPrincipal(
        Long userId,
        String userEmail,
        String passwordHash,
        UserRole userRole,
        UserAccountStatus userAccountStatus,
        Integer authVersion
) implements AuthenticatedUser {

    public UserPrincipal(
            Long userId,
            String userEmail,
            String passwordHash,
            UserRole userRole,
            UserAccountStatus userAccountStatus
    ) {
        this(userId, userEmail, passwordHash, userRole, userAccountStatus, 0);
    }

    @Override
    public Long getUserId() {
        return userId;
    }

    @Override
    public String getUserEmail() {
        return userEmail;
    }

    @Override
    public UserRole getUserRole() {
        return userRole;
    }

    @Override
    public Integer getAuthVersion() {
        return authVersion != null ? authVersion : 0;
    }

    @Override
    public String getUsername() {
        return userEmail;
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + userRole.name()));
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return userAccountStatus != UserAccountStatus.SUSPENDED;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return userAccountStatus == UserAccountStatus.ACTIVE;
    }
}

