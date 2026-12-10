package com.cineswift.ticket.api.dto;

import com.cineswift.ticket.api.model.TicketStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TicketResponse {
    private Long ticketId;
    private String ticketNumber;
    private Long bookingId;
    private Long userId;
    private Long showId;
    private TicketStatus status;
    private Instant issuedAt;
}

