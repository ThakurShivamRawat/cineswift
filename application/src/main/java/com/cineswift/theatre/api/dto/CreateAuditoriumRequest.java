package com.cineswift.theatre.api.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;

@Getter
public class CreateAuditoriumRequest {

    @NotBlank(message = "Auditorium name is required")
    private String auditoriumName;

    @NotNull(message = "Number of rows is required")
    @Min(value = 1, message = "Auditorium must have at least 1 row")
    private Integer rows;

    @NotNull(message = "Number of columns is required")
    @Min(value = 1, message = "Auditorium must have at least 1 column")
    private Integer columns;

    @JsonCreator
    public CreateAuditoriumRequest(
            @JsonProperty("auditoriumName") String auditoriumName,
            @JsonProperty("rows") Integer rows,
            @JsonProperty("columns") Integer columns
    ) {
        this.auditoriumName = auditoriumName != null ? auditoriumName.trim() : null;
        this.rows = rows;
        this.columns = columns;
    }
}
