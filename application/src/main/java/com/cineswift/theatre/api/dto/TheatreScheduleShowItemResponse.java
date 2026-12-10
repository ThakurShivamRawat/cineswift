package com.cineswift.theatre.api.dto;

import com.cineswift.show.api.model.ShowStatus;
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
public class TheatreScheduleShowItemResponse {

    private Long showId;
    private Long movieId;
    private String movieTitle;
    private Long movieReleaseId;
    private Long auditoriumId;
    private String auditoriumName;
    private Long projectionId;
    private String projectionFormat;
    private LocalDate showDate;
    private LocalTime showStartTime;
    private ShowStatus showStatus;
}
