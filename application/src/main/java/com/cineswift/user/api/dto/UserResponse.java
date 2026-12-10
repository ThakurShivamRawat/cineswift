package com.cineswift.user.api.dto;

import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.time.Instant;
import java.time.LocalDate;

@Getter
@AllArgsConstructor
@Builder
public class UserResponse {

    private Long userId;
    private String fullName;
    private LocalDate dob;
    private String email;
    private String phoneNumber;
    private UserRole role;
    private UserAccountStatus accountStatus;
    private Instant createdAt;
    private Instant updatedAt;
}

