package com.cineswift.movie.api.dto;

import com.cineswift.movie.api.model.MovieStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.Set;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode
public class MovieResponse {

    private Long movieId;
    private String movieTitle;
    private String movieDescription;
    private MovieStatus movieStatus;
    private Set<String> posterUrls;
    private Set<String> trailerUrls;
    private Set<GenreResponse> genres;
    private Instant createdAt;
    private Instant updatedAt;
}
