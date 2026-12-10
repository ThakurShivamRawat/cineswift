package com.cineswift.movie.api.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.Set;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UpdateMovieRequest {

    private String movieTitle;

    private String movieDescription;

    private Set<String> posterUrls;

    private Set<String> trailerUrls;

    private Set<Long> genreIds;
}
