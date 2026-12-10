package com.cineswift.schedule.api.dto;

import com.cineswift.schedule.api.model.ScheduleStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ScheduleResponse {

    private Long scheduleId;
    private Long theatreId;
    private LocalDate fromDate;
    private LocalDate toDate;
    private LocalDate bookingStartDate;
    private ScheduleStatus scheduleStatus;
    private Set<ScheduleMovieReleaseReference> movieReleases;
    private Instant createdAt;
    private Instant updatedAt;
}
