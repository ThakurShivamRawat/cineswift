package com.cineswift.booking.internal.guard;

import com.cineswift.booking.api.model.BookingSeatStatus;
import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.api.spi.BookingCancellationHandler;
import com.cineswift.booking.internal.entity.Booking;
import com.cineswift.booking.internal.entity.BookingSeat;
import com.cineswift.booking.internal.entity.ShowInventory;
import com.cineswift.booking.internal.redis.InventoryCacheEvictor;
import com.cineswift.booking.internal.repository.BookingRepository;
import com.cineswift.booking.internal.repository.BookingSeatRepository;
import com.cineswift.booking.internal.repository.ShowInventoryRepository;
import com.cineswift.booking.internal.service.ShowInventoryStatusHelper;
import com.cineswift.common.exception.ConflictException;
import com.cineswift.show.api.spi.ShowConfigurationChange;
import com.cineswift.show.api.spi.ShowModificationGuard;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class BookingShowModificationGuard implements ShowModificationGuard {

    private final BookingRepository bookingRepository;
    private final BookingSeatRepository bookingSeatRepository;
    private final ShowInventoryRepository showInventoryRepository;
    private final InventoryCacheEvictor inventoryCacheEvictor;
    private final com.cineswift.common.observability.CineSwiftMetrics cineSwiftMetrics;
    private final List<BookingCancellationHandler> cancellationHandlers;
    private final ShowInventoryStatusHelper inventoryStatusHelper;
    private final Clock clock;

    @Override
    public void checkShowModifiable(Long showId, ShowConfigurationChange change) {
        if (change == ShowConfigurationChange.CANCEL) {
            // Authorized cancellation is not blocked by active holds or confirmed bookings
            return;
        }

        String op = change == ShowConfigurationChange.DELETE ? "delete" : "modify";

        // 1. Check ANY persistent bookings in PostgreSQL (including CANCELLED)
        if (bookingRepository.existsByShowId(showId)) {
            throw new ConflictException("Cannot " + op + " show " + showId + " because booking records exist");
        }

        // 2. Check active temporary holds in PostgreSQL show_inventory
        if (showInventoryRepository.existsActiveHoldsForShow(showId, Instant.now(effectiveClock()))) {
            throw new ConflictException("Cannot " + op + " show " + showId + " because active seat holds are in progress");
        }
    }

    private Clock effectiveClock() {
        return clock != null ? clock : Clock.system(ZoneId.of("Asia/Kolkata"));
    }

    @Override
    public void handleShowCancelled(Long showId) {
        // Strict deterministic lock order:
        // Show is already locked FOR UPDATE by cancelShow.
        // 1. Lock Bookings in ascending booking_id order FOR UPDATE
        List<Booking> activeBookings = bookingRepository.findByShowIdAndBookingStatusInOrderByBookingIdAscForUpdate(
                showId, List.of(BookingStatus.CONFIRMED, BookingStatus.PENDING_PAYMENT));

        if (!activeBookings.isEmpty()) {
            for (Booking booking : activeBookings) {
                BookingStatus previousStatus = booking.getBookingStatus();
                booking.setBookingStatus(BookingStatus.CANCELLED);
                booking.setCancellationReason("Show cancelled");
                bookingRepository.save(booking);
                cineSwiftMetrics.recordBookingStatusTransitionCommitted(previousStatus.name(), "CANCELLED");
            }

            // 2. Process required payment and ticket cancellation for the whole affected set before locking seats
            // Handlers are executed in order (@Order(1) Payment, @Order(2) Ticket)
            // Payment handler locks payments in global ascending payment_id order
            if (cancellationHandlers != null) {
                List<Long> bookingIds = activeBookings.stream().map(Booking::getBookingId).toList();
                for (BookingCancellationHandler handler : cancellationHandlers) {
                    handler.onBookingsCancelled(bookingIds);
                }
            }

            // 3. Lock BookingSeats in ascending seat_id order FOR UPDATE
            for (Booking booking : activeBookings) {
                List<BookingSeat> seats = bookingSeatRepository.findByBookingIdOrderBySeatIdAscForUpdate(booking.getBookingId());
                for (BookingSeat seat : seats) {
                    if (seat.getSeatStatus() == BookingSeatStatus.BOOKED) {
                        seat.setSeatStatus(BookingSeatStatus.CANCELLED);
                        bookingSeatRepository.save(seat);
                    }
                }
            }

            log.info("Transactionally cancelled {} bookings for show {}", activeBookings.size(), showId);
        }

        // 3. Lock ShowInventory in ascending seat_id order FOR UPDATE and release respecting parent status
        List<ShowInventory> heldOrBooked = showInventoryRepository.findByShowIdOrderBySeatIdAscForUpdate(showId);
        inventoryStatusHelper.releaseInventoryRowsRespectingParentStatus(showId, heldOrBooked);
        showInventoryRepository.saveAll(heldOrBooked);
    }

    @Override
    public void onShowCancelled(Long showId) {
        inventoryCacheEvictor.evict(showId);
    }
}
