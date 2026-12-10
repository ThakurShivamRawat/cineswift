package com.cineswift.movie.api.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreateMovieReleaseRequest {

    @NotNull(message = "Language ID is required")
    private Long languageId;

    @NotNull(message = "Certificate ID is required")
    private Long certificateId;

    @NotNull(message = "Movie duration is required")
    @Positive(message = "Movie duration must be greater than zero")
    private Integer movieDuration;

    @NotNull(message = "Release date is required")
    private LocalDate releaseDate;
}
