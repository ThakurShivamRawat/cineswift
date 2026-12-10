package com.cineswift.auth.api.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;

@Getter
public class ChangePasswordRequest {

    @NotBlank(message = "Current password is required")
    private final String currentPassword;

    @NotBlank(message = "New password is required")
    @Size(min = 8, message = "Password must be at least 8 characters")
    private final String newPassword;

    @JsonCreator
    public ChangePasswordRequest(
            @JsonProperty("currentPassword") @JsonAlias("current_password") String currentPassword,
            @JsonProperty("newPassword") @JsonAlias("new_password") String newPassword) {
        this.currentPassword = currentPassword;
        this.newPassword = newPassword;
    }
}

