package com.cineswift.user.api.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Size;
import lombok.Getter;

import java.time.LocalDate;

@Getter
public class CreateUserRequest {

    @NotBlank(message = "Full name is required")
    private String fullName;

    @NotNull(message = "Date of birth is required")
    @Past(message = "Date of birth must be in the past")
    private LocalDate dob;

    @NotBlank(message = "Email is required")
    @Email(message = "Invalid email format")
    private String email;

    @NotBlank(message = "Password is required")
    @Size(min = 8, message = "Password must be at least 8 characters")
    private String password;

    private String phoneNumber;

    @JsonCreator
    public CreateUserRequest(
            @JsonProperty("fullName") String fullName,
            @JsonProperty("dob") LocalDate dob,
            @JsonProperty("email") String email,
            @JsonProperty("password") String password,
            @JsonProperty("phoneNumber") String phoneNumber
    ) {
        this.fullName = fullName != null ? fullName.trim() : null;
        this.dob = dob;
        this.email = email != null ? email.trim() : null;
        this.password = password;
        this.phoneNumber = phoneNumber != null ? phoneNumber.trim() : null;
    }
}
