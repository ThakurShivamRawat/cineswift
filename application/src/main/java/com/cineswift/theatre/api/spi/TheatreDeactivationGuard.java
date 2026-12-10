package com.cineswift.theatre.api.spi;

import java.util.List;

public interface TheatreDeactivationGuard {

    /**
     * Validates whether the specified theatre and its auditoriums can be manually deactivated.
     */
    void validateCanDeactivateTheatre(Long theatreId, List<Long> auditoriumIds);

    /**
     * Validates whether the specified theatre and its auditoriums can be permanently soft-deleted.
     */
    default void validateCanDeleteTheatre(Long theatreId, List<Long> auditoriumIds) {}

    /**
     * Validates whether the specified auditorium can be manually deactivated.
     */
    default void validateCanDeactivateAuditorium(Long auditoriumId) {}

    /**
     * Validates whether the specified auditorium can be permanently soft-deleted.
     */
    default void validateCanDeleteAuditorium(Long auditoriumId) {}

    /**
     * Validates whether the specified section can be manually deactivated.
     */
    default void validateCanDeactivateSection(Long sectionId, List<Long> seatIds) {}

    /**
     * Validates whether the specified section can be manually deactivated.
     */
    default void validateCanDeactivateSection(Long auditoriumId, Long sectionId, List<Long> seatIds) {
        validateCanDeactivateSection(sectionId, seatIds);
    }

    /**
     * Validates whether the specified section can be permanently soft-deleted.
     */
    default void validateCanDeleteSection(Long auditoriumId, Long sectionId, List<Long> seatIds) {}

    /**
     * Validates whether the specified seat can be manually deactivated.
     */
    default void validateCanDeactivateSeat(Long seatId) {}

    /**
     * Validates whether the specified seat can be manually deactivated.
     */
    default void validateCanDeactivateSeat(Long auditoriumId, Long seatId) {
        validateCanDeactivateSeat(seatId);
    }

    /**
     * Validates whether the specified seat can be permanently soft-deleted.
     */
    default void validateCanDeleteSeat(Long auditoriumId, Long seatId) {}
}
