package com.cineswift.movie.api.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MovieTheatreShowsResponse {

    private Long theatreId;
    private String theatreName;
    private String city;
    private String locality;
    private String addressLine;
    private List<MovieShowItemResponse> shows;
}
