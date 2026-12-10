package com.cineswift.user.api.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;

@Getter
public class AdminResetPasswordRequest {

    @NotBlank(message = "New password is required")
    @Size(min = 8, message = "Password must be at least 8 characters")
    private final String newPassword;

    @JsonCreator
    public AdminResetPasswordRequest(@JsonProperty("newPassword") String newPassword) {
        this.newPassword = newPassword;
    }
}

