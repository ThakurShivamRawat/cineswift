package com.cineswift.user.api.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;

import java.time.LocalDate;

@Getter
public class UpdateUserProfileRequest {

    @Size(min = 1, max = 100, message = "Full name must be between 1 and 100 characters")
    private final String fullName;

    @Past(message = "Date of birth must be in the past")
    private final LocalDate dob;

    @Pattern(regexp = "^\\+?[0-9]{7,15}$", message = "Invalid phone number format")
    private final String phoneNumber;

    @JsonCreator
    public UpdateUserProfileRequest(
            @JsonProperty("fullName") String fullName,
            @JsonProperty("dob") LocalDate dob,
            @JsonProperty("phoneNumber") String phoneNumber
    ) {
        this.fullName = fullName != null ? fullName.trim() : null;
        this.dob = dob;
        this.phoneNumber = phoneNumber != null ? phoneNumber.trim() : null;
    }
}
