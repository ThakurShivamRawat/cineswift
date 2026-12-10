package com.cineswift.theatre.api.spi;

public interface TheatreLayoutGuard {

    /**
     * Validates whether the physical seating layout of the specified auditorium can be modified.
     * Must throw ConflictException if physical layout is locked (e.g. any show has ever been scheduled for the auditorium).
     *
     * @param auditoriumId the auditorium ID
     */
    void validateCanModifyLayout(Long auditoriumId);
}

