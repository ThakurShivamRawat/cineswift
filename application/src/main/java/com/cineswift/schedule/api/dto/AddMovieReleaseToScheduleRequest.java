package com.cineswift.schedule.api.dto;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AddMovieReleaseToScheduleRequest {

    @NotNull(message = "movieId is required")
    private Long movieId;

    @NotNull(message = "movieReleaseId is required")
    private Long movieReleaseId;
}
