package com.cineswift.show.api.exception;

public class AuditoriumTheatreMismatchException extends IllegalArgumentException {

    public AuditoriumTheatreMismatchException(Long auditoriumId, Long auditoriumTheatreId, Long scheduleTheatreId) {
        super(String.format("Auditorium %d belongs to theatre %d, but schedule belongs to theatre %d",
                auditoriumId, auditoriumTheatreId, scheduleTheatreId));
    }
}
