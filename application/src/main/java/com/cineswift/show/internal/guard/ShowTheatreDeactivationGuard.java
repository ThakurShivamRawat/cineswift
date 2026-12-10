package com.cineswift.show.internal.guard;

import com.cineswift.common.exception.ConflictException;
import com.cineswift.show.api.model.ShowStatus;
import com.cineswift.show.internal.repository.ShowRepository;
import com.cineswift.theatre.api.exception.AuditoriumDependencyConflictException;
import com.cineswift.theatre.api.spi.TheatreDeactivationGuard;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class ShowTheatreDeactivationGuard implements TheatreDeactivationGuard {

    private final ShowRepository showRepository;

    @Override
    public void validateCanDeactivateTheatre(Long theatreId, List<Long> auditoriumIds) {
        // Deactivation is permitted despite SCHEDULED shows; new Shows/holds/bookings are blocked while INACTIVE.
    }

    @Override
    public void validateCanDeleteTheatre(Long theatreId, List<Long> auditoriumIds) {
        if (auditoriumIds == null || auditoriumIds.isEmpty()) {
            return;
        }
        boolean hasScheduledShows = showRepository.existsByAuditoriumIdInAndShowStatus(
                auditoriumIds, ShowStatus.SCHEDULED);
        if (hasScheduledShows) {
            log.warn("Soft-deletion blocked for theatre {}: active SCHEDULED shows exist in auditoriums {}",
                    theatreId, auditoriumIds);
            throw new ConflictException("Cannot delete theatre: one or more auditoriums have scheduled shows");
        }
    }

    @Override
    public void validateCanDeactivateAuditorium(Long auditoriumId) {
        // Deactivation is permitted despite SCHEDULED shows; new Shows/holds/bookings are blocked while INACTIVE.
    }

    @Override
    public void validateCanDeleteAuditorium(Long auditoriumId) {
        if (auditoriumId == null) {
            return;
        }
        boolean hasScheduledShows = showRepository.existsByAuditoriumIdInAndShowStatus(
                List.of(auditoriumId), ShowStatus.SCHEDULED);
        if (hasScheduledShows) {
            log.warn("Soft-deletion blocked for auditorium {}: active SCHEDULED shows exist in this auditorium",
                    auditoriumId);
            throw new AuditoriumDependencyConflictException("Cannot delete auditorium: scheduled shows exist in this auditorium");
        }
    }

    @Override
    public void validateCanDeactivateSection(Long auditoriumId, Long sectionId, List<Long> seatIds) {
        // Section deactivation is permitted despite SCHEDULED shows; show_inventory rows transition to INACTIVE.
    }

    @Override
    public void validateCanDeleteSection(Long auditoriumId, Long sectionId, List<Long> seatIds) {
        if (auditoriumId == null) {
            return;
        }
        boolean hasScheduledShows = showRepository.existsByAuditoriumIdInAndShowStatus(
                List.of(auditoriumId), ShowStatus.SCHEDULED);
        if (hasScheduledShows) {
            log.warn("Soft-deletion blocked for section {}: active SCHEDULED shows exist in auditorium {}",
                    sectionId, auditoriumId);
            throw new ConflictException("Cannot delete section: auditorium has scheduled shows");
        }
    }

    @Override
    public void validateCanDeactivateSeat(Long auditoriumId, Long seatId) {
        // Seat deactivation is permitted despite SCHEDULED shows; show_inventory rows transition to INACTIVE.
    }

    @Override
    public void validateCanDeleteSeat(Long auditoriumId, Long seatId) {
        if (auditoriumId == null) {
            return;
        }
        boolean hasScheduledShows = showRepository.existsByAuditoriumIdInAndShowStatus(
                List.of(auditoriumId), ShowStatus.SCHEDULED);
        if (hasScheduledShows) {
            log.warn("Soft-deletion blocked for seat {}: active SCHEDULED shows exist in auditorium {}",
                    seatId, auditoriumId);
            throw new ConflictException("Cannot delete seat: auditorium has scheduled shows");
        }
    }
}

