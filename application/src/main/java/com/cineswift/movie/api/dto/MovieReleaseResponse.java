package com.cineswift.movie.api.dto;

import com.cineswift.movie.api.model.MovieReleaseStatus;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode
public class MovieReleaseResponse {

    private Long movieId;
    private Long movieReleaseId;
    private MovieReleaseStatus releaseStatus;
    private Integer movieDuration;
    private LocalDate releaseDate;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private LanguageResponse language;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private CertificateResponse certificate;
    private Instant createdAt;
    private Instant updatedAt;
}
