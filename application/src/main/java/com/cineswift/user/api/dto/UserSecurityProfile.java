package com.cineswift.user.api.dto;

import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;

public record UserSecurityProfile(
        Long userId,
        String email,
        UserRole role,
        UserAccountStatus accountStatus,
        Integer authVersion
) {
    public UserSecurityProfile(Long userId, String email, UserRole role, UserAccountStatus accountStatus) {
        this(userId, email, role, accountStatus, 0);
    }
}

