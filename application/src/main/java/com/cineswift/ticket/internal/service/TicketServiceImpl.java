package com.cineswift.ticket.internal.service;

import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.dto.booking.BookingSeatResponse;
import com.cineswift.booking.api.exception.HoldAccessDeniedException;
import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.common.exception.ConflictException;
import com.cineswift.common.exception.ResourceNotFoundException;
import com.cineswift.movie.api.dto.MovieResponse;
import com.cineswift.movie.api.service.MovieService;
import com.cineswift.show.api.dto.ShowResponse;
import com.cineswift.show.api.model.ShowStatus;
import com.cineswift.show.api.service.ShowService;
import com.cineswift.theatre.api.dto.AuditoriumResponse;
import com.cineswift.theatre.api.dto.SeatResponse;
import com.cineswift.theatre.api.service.AuditoriumService;
import com.cineswift.theatre.api.service.SeatService;
import com.cineswift.theatre.api.service.TheatreService;
import com.cineswift.ticket.api.dto.TicketResponse;
import com.cineswift.ticket.api.dto.TicketVerifyResponse;
import com.cineswift.ticket.api.model.TicketStatus;
import com.cineswift.ticket.api.service.TicketService;
import com.cineswift.ticket.internal.entity.Ticket;
import com.cineswift.ticket.internal.pdf.TicketPdfGenerator;
import com.cineswift.ticket.internal.repository.TicketRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class TicketServiceImpl implements TicketService {

    private final TicketRepository ticketRepository;
    private final TicketPdfGenerator ticketPdfGenerator;
    private final BookingService bookingService;
    private final ShowService showService;
    private final MovieService movieService;
    private final AuditoriumService auditoriumService;
    private final TheatreService theatreService;
    private final SeatService seatService;

    @Override
    @Transactional
    public TicketResponse issueTicket(Long bookingId) {
        if (bookingId == null) {
            throw new IllegalArgumentException("Booking ID must not be null");
        }

        Optional<Ticket> existingTicket = ticketRepository.findByBookingId(bookingId);
        if (existingTicket.isPresent()) {
            return toResponse(existingTicket.get());
        }

        BookingResponse booking = bookingService.getBookingById(bookingId);
        String ticketNumber = "TKT-" + UUID.randomUUID().toString().replace("-", "").toUpperCase(Locale.ROOT);

        Ticket ticket = Ticket.builder()
                .ticketNumber(ticketNumber)
                .bookingId(bookingId)
                .userId(booking.getUserId())
                .showId(booking.getShowId())
                .status(TicketStatus.ACTIVE)
                .build();

        ticket = ticketRepository.save(ticket);
        log.info("Issued ticket {} (number: {}) for booking {}", ticket.getTicketId(), ticketNumber, bookingId);
        return toResponse(ticket);
    }

    @Override
    @Transactional(readOnly = true)
    public TicketResponse getTicketByBookingId(Long bookingId, Long authenticatedUserId, boolean isAdmin) {
        if (bookingId == null || authenticatedUserId == null) {
            throw new IllegalArgumentException("Booking ID and User ID must not be null");
        }

        Ticket ticket = ticketRepository.findByBookingId(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Ticket not found for booking: " + bookingId));

        if (!isAdmin && !ticket.getUserId().equals(authenticatedUserId)) {
            throw new HoldAccessDeniedException("Ticket does not belong to authenticated user");
        }

        return toResponse(ticket);
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] generateTicketPdf(Long bookingId, Long authenticatedUserId, boolean isAdmin) {
        if (bookingId == null || authenticatedUserId == null) {
            throw new IllegalArgumentException("Booking ID and User ID must not be null");
        }

        Ticket ticket = ticketRepository.findByBookingId(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Ticket not found for booking: " + bookingId));

        if (!isAdmin && !ticket.getUserId().equals(authenticatedUserId)) {
            throw new HoldAccessDeniedException("Ticket does not belong to authenticated user");
        }

        BookingResponse booking = bookingService.getBookingById(bookingId);
        if (ticket.getStatus() == TicketStatus.CANCELLED || booking.getBookingStatus() != BookingStatus.CONFIRMED) {
            throw new ConflictException("Ticket is cancelled and cannot be generated");
        }
        ShowResponse show = showService.findHistoricalShowById(booking.getShowId())
                .orElseThrow(() -> new ResourceNotFoundException("Show not found for booking: " + booking.getShowId()));
        MovieResponse movie = movieService.getMovieById(show.getMovieId());
        AuditoriumResponse auditorium = auditoriumService.getAuditorium(show.getAuditoriumId());
        var theatre = theatreService.getManagementTheatre(auditorium.getTheatreId(), null, true);

        List<String> seatLabels = new ArrayList<>();
        if (booking.getSeats() != null) {
            for (BookingSeatResponse s : booking.getSeats()) {
                SeatResponse seat = seatService.getSeat(s.getSeatId());
                seatLabels.add(seat.getRowName() + seat.getSeatPosition());
            }
        }

        String verificationData = "CINESWIFT:TKT=" + ticket.getTicketNumber() + "|BKG=" + booking.getBookingReference();

        return ticketPdfGenerator.generateTicketPdf(
                ticket.getTicketNumber(),
                booking.getBookingReference(),
                movie.getMovieTitle(),
                theatre.getTheatreName(),
                auditorium.getAuditoriumName(),
                show.getShowDate(),
                show.getShowStartTime(),
                seatLabels,
                booking.getTotalAmount(),
                "INR",
                verificationData
        );
    }

    @Override
    @Transactional(readOnly = true)
    public TicketVerifyResponse verifyTicket(String ticketNumber) {
        if (ticketNumber == null || ticketNumber.isBlank()) {
            return TicketVerifyResponse.builder().valid(false).build();
        }

        Optional<Ticket> ticketOpt = ticketRepository.findByTicketNumber(ticketNumber.trim());
        if (ticketOpt.isEmpty()) {
            return TicketVerifyResponse.builder().valid(false).ticketNumber(ticketNumber).build();
        }

        Ticket ticket = ticketOpt.get();
        BookingResponse booking = bookingService.getBookingById(ticket.getBookingId());
        ShowResponse show = showService.findHistoricalShowById(ticket.getShowId())
                .orElseThrow(() -> new ResourceNotFoundException("Show not found for ticket: " + ticket.getShowId()));
        MovieResponse movie = movieService.getMovieById(show.getMovieId());
        AuditoriumResponse auditorium = auditoriumService.getAuditorium(show.getAuditoriumId());
        var theatre = theatreService.getManagementTheatre(auditorium.getTheatreId(), null, true);

        List<String> seatLabels = new ArrayList<>();
        if (booking.getSeats() != null) {
            for (BookingSeatResponse s : booking.getSeats()) {
                SeatResponse seat = seatService.getSeat(s.getSeatId());
                seatLabels.add(seat.getRowName() + seat.getSeatPosition());
            }
        }

        boolean isValid = ticket.getStatus() == TicketStatus.ACTIVE
                && booking.getBookingStatus() == BookingStatus.CONFIRMED
                && show.getShowStatus() != ShowStatus.COMPLETED
                && show.getShowStatus() != ShowStatus.CANCELLED;

        TicketStatus reportedStatus = ticket.getStatus();
        if (booking.getBookingStatus() == BookingStatus.CANCELLED || show.getShowStatus() == ShowStatus.CANCELLED) {
            reportedStatus = TicketStatus.CANCELLED;
        }

        return TicketVerifyResponse.builder()
                .valid(isValid)
                .ticketNumber(ticket.getTicketNumber())
                .bookingReference(booking.getBookingReference())
                .showId(ticket.getShowId())
                .movieTitle(movie.getMovieTitle())
                .theatreName(theatre.getTheatreName())
                .auditoriumName(auditorium.getAuditoriumName())
                .showDate(show.getShowDate())
                .showStartTime(show.getShowStartTime())
                .seatNumbers(seatLabels)
                .ticketStatus(reportedStatus)
                .issuedAt(ticket.getIssuedAt())
                .build();
    }

    private TicketResponse toResponse(Ticket ticket) {
        return TicketResponse.builder()
                .ticketId(ticket.getTicketId())
                .ticketNumber(ticket.getTicketNumber())
                .bookingId(ticket.getBookingId())
                .userId(ticket.getUserId())
                .showId(ticket.getShowId())
                .status(ticket.getStatus())
                .issuedAt(ticket.getIssuedAt())
                .build();
    }
}

