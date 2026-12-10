package com.cineswift.booking.internal.guard;

import com.cineswift.booking.internal.repository.BookingRepository;
import com.cineswift.booking.internal.repository.BookingSeatRepository;
import com.cineswift.booking.internal.repository.ShowInventoryRepository;
import com.cineswift.common.exception.ConflictException;
import com.cineswift.theatre.api.spi.TheatreDeactivationGuard;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

@Component
@Slf4j
public class BookingTheatreDeactivationGuard implements TheatreDeactivationGuard {

    private final BookingRepository bookingRepository;
    private final BookingSeatRepository bookingSeatRepository;
    private final ShowInventoryRepository showInventoryRepository;
    private final Clock clock;

    public BookingTheatreDeactivationGuard(
            BookingRepository bookingRepository,
            BookingSeatRepository bookingSeatRepository,
            ShowInventoryRepository showInventoryRepository) {
        this(bookingRepository, bookingSeatRepository, showInventoryRepository,
                Clock.system(ZoneId.of("Asia/Kolkata")));
    }

    @Autowired
    public BookingTheatreDeactivationGuard(
            BookingRepository bookingRepository,
            BookingSeatRepository bookingSeatRepository,
            ShowInventoryRepository showInventoryRepository,
            Clock clock) {
        this.bookingRepository = bookingRepository;
        this.bookingSeatRepository = bookingSeatRepository;
        this.showInventoryRepository = showInventoryRepository;
        this.clock = clock;
    }

    private Clock effectiveClock() {
        return clock != null ? clock : Clock.system(ZoneId.of("Asia/Kolkata"));
    }

    @Override
    public void validateCanDeactivateTheatre(Long theatreId, List<Long> auditoriumIds) {
        // Deactivation permitted even with active bookings/holds; existing holds keep original expiry and pending payments still complete.
    }

    @Override
    public void validateCanDeleteTheatre(Long theatreId, List<Long> auditoriumIds) {
        if (auditoriumIds == null || auditoriumIds.isEmpty()) {
            return;
        }

        boolean hasBlockingBookings = bookingRepository.existsBlockingBookingsForAuditoriums(auditoriumIds);
        if (hasBlockingBookings) {
            log.warn("Soft-deletion blocked for theatre {}: active bookings exist on scheduled shows in auditoriums {}",
                    theatreId, auditoriumIds);
            throw new ConflictException("Cannot delete theatre: one or more auditoriums have active bookings on scheduled shows");
        }

        boolean hasActiveHolds = showInventoryRepository.existsActiveHoldsForAuditoriums(auditoriumIds, Instant.now(effectiveClock()));
        if (hasActiveHolds) {
            log.warn("Soft-deletion blocked for theatre {}: active unexpired holds exist on scheduled shows in auditoriums {}",
                    theatreId, auditoriumIds);
            throw new ConflictException("Cannot delete theatre: one or more auditoriums have unexpired active seat holds");
        }
    }

    @Override
    public void validateCanDeactivateAuditorium(Long auditoriumId) {
        // Deactivation permitted even with active bookings/holds.
    }

    @Override
    public void validateCanDeleteAuditorium(Long auditoriumId) {
        if (auditoriumId == null) {
            return;
        }

        List<Long> auditoriumIds = List.of(auditoriumId);
        boolean hasBlockingBookings = bookingRepository.existsBlockingBookingsForAuditoriums(auditoriumIds);
        if (hasBlockingBookings) {
            log.warn("Soft-deletion blocked for auditorium {}: active bookings exist on scheduled shows", auditoriumId);
            throw new ConflictException("Cannot delete auditorium: active bookings exist on scheduled shows in this auditorium");
        }

        boolean hasActiveHolds = showInventoryRepository.existsActiveHoldsForAuditoriums(auditoriumIds, Instant.now(effectiveClock()));
        if (hasActiveHolds) {
            log.warn("Soft-deletion blocked for auditorium {}: active unexpired holds exist on scheduled shows", auditoriumId);
            throw new ConflictException("Cannot delete auditorium: active unexpired seat holds exist in this auditorium");
        }
    }

    @Override
    public void validateCanDeactivateSection(Long sectionId, List<Long> seatIds) {
        // Section deactivation permitted; TheatreInventorySyncHandler transitions AVAILABLE -> INACTIVE and releases holds while preserving BOOKED.
    }

    @Override
    public void validateCanDeleteSection(Long auditoriumId, Long sectionId, List<Long> seatIds) {
        if (seatIds == null || seatIds.isEmpty()) {
            return;
        }

        boolean hasBlockingBookings = bookingSeatRepository.existsBlockingBookingsForSeats(seatIds);
        if (hasBlockingBookings) {
            log.warn("Soft-deletion blocked for section {}: active bookings exist on scheduled shows for seats", sectionId);
            throw new ConflictException("Cannot delete section: active bookings exist on scheduled shows for seats in this section");
        }

        boolean hasActiveHolds = showInventoryRepository.existsActiveHoldsForSeats(seatIds, Instant.now(effectiveClock()));
        if (hasActiveHolds) {
            log.warn("Soft-deletion blocked for section {}: active unexpired holds exist on scheduled shows for seats", sectionId);
            throw new ConflictException("Cannot delete section: active unexpired seat holds exist for seats in this section");
        }
    }

    @Override
    public void validateCanDeactivateSeat(Long seatId) {
        // Seat deactivation permitted; TheatreInventorySyncHandler transitions AVAILABLE -> INACTIVE and releases holds while preserving BOOKED.
    }

    @Override
    public void validateCanDeleteSeat(Long auditoriumId, Long seatId) {
        if (seatId == null) {
            return;
        }

        List<Long> seatIds = List.of(seatId);
        boolean hasBlockingBookings = bookingSeatRepository.existsBlockingBookingsForSeats(seatIds);
        if (hasBlockingBookings) {
            log.warn("Soft-deletion blocked for seat {}: active bookings exist on scheduled shows for this seat", seatId);
            throw new ConflictException("Cannot delete seat: active bookings exist on scheduled shows for this seat");
        }

        boolean hasActiveHolds = showInventoryRepository.existsActiveHoldsForSeats(seatIds, Instant.now(effectiveClock()));
        if (hasActiveHolds) {
            log.warn("Soft-deletion blocked for seat {}: active unexpired holds exist on scheduled shows for this seat", seatId);
            throw new ConflictException("Cannot delete seat: active unexpired seat hold exists for this seat");
        }
    }
}
