package com.cineswift.theatre.api.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;

@Getter
public class CreateSeatRequest {

    @NotBlank(message = "Row name is required")
    private String rowName;

    @NotNull(message = "Seat position is required")
    @Min(value = 1, message = "Seat position must be at least 1")
    private Integer seatPosition;

    @NotNull(message = "Grid row is required")
    @Min(value = 0, message = "Grid row must be non-negative")
    private Integer gridRow;

    @NotNull(message = "Grid column is required")
    @Min(value = 0, message = "Grid column must be non-negative")
    private Integer gridCol;

    @JsonCreator
    public CreateSeatRequest(
            @JsonProperty("rowName") String rowName,
            @JsonProperty("seatPosition") Integer seatPosition,
            @JsonProperty("gridRow") Integer gridRow,
            @JsonProperty("gridCol") Integer gridCol
    ) {
        this.rowName = rowName != null ? rowName.trim() : null;
        this.seatPosition = seatPosition;
        this.gridRow = gridRow;
        this.gridCol = gridCol;
    }
}
