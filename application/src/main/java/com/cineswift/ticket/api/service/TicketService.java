package com.cineswift.ticket.api.service;

import com.cineswift.ticket.api.dto.TicketResponse;
import com.cineswift.ticket.api.dto.TicketVerifyResponse;

public interface TicketService {

    TicketResponse issueTicket(Long bookingId);

    TicketResponse getTicketByBookingId(Long bookingId, Long authenticatedUserId, boolean isAdmin);

    byte[] generateTicketPdf(Long bookingId, Long authenticatedUserId, boolean isAdmin);

    TicketVerifyResponse verifyTicket(String ticketNumber);
}

