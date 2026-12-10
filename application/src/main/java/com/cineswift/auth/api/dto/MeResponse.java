package com.cineswift.auth.api.dto;

public record MeResponse(
        Long userId,
        String email,
        String role
) {
}

