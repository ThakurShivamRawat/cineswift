package com.cineswift.ticket.internal.handler;

import com.cineswift.booking.api.spi.BookingCancellationHandler;
import com.cineswift.ticket.api.model.TicketStatus;
import com.cineswift.ticket.internal.repository.TicketRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@Order(2)
@RequiredArgsConstructor
@Slf4j
public class TicketBookingCancellationHandler implements BookingCancellationHandler {

    private final TicketRepository ticketRepository;

    @Override
    public void onBookingCancelled(Long bookingId) {
        if (bookingId == null) {
            return;
        }
        ticketRepository.findByBookingId(bookingId).ifPresent(ticket -> {
            if (ticket.getStatus() != TicketStatus.CANCELLED) {
                ticket.setStatus(TicketStatus.CANCELLED);
                ticketRepository.save(ticket);
                log.info("Cancelled ticket {} for cancelled booking {}", ticket.getTicketNumber(), bookingId);
            }
        });
    }

    @Override
    public void onBookingsCancelled(List<Long> bookingIds) {
        if (bookingIds == null || bookingIds.isEmpty()) {
            return;
        }
        for (Long bookingId : bookingIds) {
            onBookingCancelled(bookingId);
        }
    }
}
