package com.cineswift.show.api.dto;

import com.cineswift.show.api.model.ShowStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ShowResponse {

    private Long showId;
    private Long scheduleId;
    private Long movieId;
    private Long movieReleaseId;
    private Long auditoriumId;
    private Long projectionId;
    private LocalDate showDate;
    private LocalTime showStartTime;
    private ShowStatus showStatus;
    private String cancellationReason;
    private Instant createdAt;
    private Instant updatedAt;
}
