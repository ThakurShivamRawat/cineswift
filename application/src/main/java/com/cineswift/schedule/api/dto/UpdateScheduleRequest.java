package com.cineswift.schedule.api.dto;

import com.cineswift.schedule.api.model.ScheduleStatus;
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
public class UpdateScheduleRequest {

    private LocalDate fromDate;

    private LocalDate toDate;

    private LocalDate bookingStartDate;

    private ScheduleStatus scheduleStatus;
}
