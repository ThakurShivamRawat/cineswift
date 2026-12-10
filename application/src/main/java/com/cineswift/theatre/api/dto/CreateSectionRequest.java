package com.cineswift.theatre.api.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;

import java.util.Locale;

@Getter
public class CreateSectionRequest {

    @NotBlank(message = "Section name is required")
    private String sectionName;

    @JsonCreator
    public CreateSectionRequest(@JsonProperty("sectionName") String sectionName) {
        this.sectionName = sectionName != null ? sectionName.trim().toUpperCase(Locale.ROOT) : null;
    }
}
