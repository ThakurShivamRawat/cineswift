package com.cineswift.theatre.api.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TheatreWeeklyScheduleResponse {

    private Long theatreId;
    private String theatreName;
    private Long scheduleId;
    private LocalDate fromDate;
    private LocalDate toDate;
    private String scheduleStatus;
    private List<ScheduleDayShowsResponse> days;
}
