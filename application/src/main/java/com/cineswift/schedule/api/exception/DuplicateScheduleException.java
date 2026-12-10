package com.cineswift.schedule.api.exception;

import com.cineswift.common.exception.ConflictException;

import java.time.LocalDate;

public class DuplicateScheduleException extends ConflictException {

    public DuplicateScheduleException(Long theatreId, LocalDate fromDate, LocalDate toDate) {
        super(String.format("Schedule already exists for theatre %d between %s and %s", theatreId, fromDate, toDate));
    }
}
