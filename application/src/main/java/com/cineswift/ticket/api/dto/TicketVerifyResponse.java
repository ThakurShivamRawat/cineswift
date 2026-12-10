package com.cineswift.ticket.api.dto;

import com.cineswift.ticket.api.model.TicketStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TicketVerifyResponse {
    private boolean valid;
    private String ticketNumber;
    private String bookingReference;
    private Long showId;
    private String movieTitle;
    private String theatreName;
    private String auditoriumName;
    private LocalDate showDate;
    private LocalTime showStartTime;
    private List<String> seatNumbers;
    private TicketStatus ticketStatus;
    private Instant issuedAt;
}

