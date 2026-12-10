package com.cineswift.movie.api.dto;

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
public class MovieShowItemResponse {

    private Long showId;
    private Long auditoriumId;
    private String auditoriumName;
    private Long projectionId;
    private String projectionFormat;
    private LocalDate showDate;
    private LocalTime showStartTime;
    private String showStatus;
}
