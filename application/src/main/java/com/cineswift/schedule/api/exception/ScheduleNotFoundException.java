package com.cineswift.schedule.api.exception;

import com.cineswift.common.exception.ResourceNotFoundException;

public class ScheduleNotFoundException extends ResourceNotFoundException {

    public ScheduleNotFoundException(Long scheduleId) {
        super(String.format("Schedule with id %d not found", scheduleId));
    }
}
