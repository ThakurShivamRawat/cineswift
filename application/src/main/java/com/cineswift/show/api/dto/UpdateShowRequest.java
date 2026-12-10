package com.cineswift.show.api.dto;

import com.cineswift.show.api.model.ShowStatus;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UpdateShowRequest {

    @NotNull(message = "Schedule ID is required")
    private Long scheduleId;

    @NotNull(message = "Movie ID is required")
    private Long movieId;

    @NotNull(message = "Movie release ID is required")
    private Long movieReleaseId;

    @NotNull(message = "Auditorium ID is required")
    private Long auditoriumId;

    @NotNull(message = "Projection ID is required")
    private Long projectionId;

    @NotNull(message = "Show date is required")
    private LocalDate showDate;

    @NotNull(message = "Show start time is required")
    private LocalTime showStartTime;

    @NotNull(message = "Show status is required")
    private ShowStatus showStatus;
}
