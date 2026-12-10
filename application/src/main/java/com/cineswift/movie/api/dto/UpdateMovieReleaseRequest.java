package com.cineswift.movie.api.dto;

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
public class UpdateMovieReleaseRequest {

    private Long languageId;

    private Long certificateId;

    @Positive(message = "Movie duration must be greater than zero")
    private Integer movieDuration;

    private LocalDate releaseDate;
}
