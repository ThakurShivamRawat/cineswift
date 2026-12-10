package com.cineswift.user.api.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import lombok.Getter;

import java.time.LocalDate;

@Getter
public class AdminUpdateUserRequest {

    @NotBlank(message = "Full name is required")
    private final String fullName;

    @NotNull(message = "Date of birth is required")
    @Past(message = "Date of birth must be in the past")
    private final LocalDate dob;

    @NotBlank(message = "Email is required")
    @Email(message = "Invalid email format")
    private final String email;

    private final String phoneNumber;

    @JsonCreator
    public AdminUpdateUserRequest(
            @JsonProperty("fullName") String fullName,
            @JsonProperty("dob") LocalDate dob,
            @JsonProperty("email") String email,
            @JsonProperty("phoneNumber") String phoneNumber
    ) {
        this.fullName = fullName != null ? fullName.trim() : null;
        this.dob = dob;
        this.email = email != null ? email.trim() : null;
        this.phoneNumber = phoneNumber != null ? phoneNumber.trim() : null;
    }
}

