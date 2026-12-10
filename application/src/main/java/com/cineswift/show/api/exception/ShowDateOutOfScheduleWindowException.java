package com.cineswift.show.api.exception;

import java.time.LocalDate;

public class ShowDateOutOfScheduleWindowException extends IllegalArgumentException {

    public ShowDateOutOfScheduleWindowException(LocalDate showDate, LocalDate fromDate, LocalDate toDate) {
        super(String.format("Show date %s is outside the parent schedule window [%s to %s]", showDate, fromDate, toDate));
    }
}
