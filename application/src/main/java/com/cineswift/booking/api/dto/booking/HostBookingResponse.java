package com.cineswift.booking.api.dto.booking;

import com.cineswift.booking.api.model.BookingStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HostBookingResponse {

    private Long bookingId;
    private String bookingReference;
    private Long showId;
    private LocalDate showDate;
    private LocalTime showStartTime;
    private String movieTitle;
    private Long theatreId;
    private String theatreName;
    private Long auditoriumId;
    private String auditoriumName;
    private String customerFullName;
    private List<String> seatLabels;
    private BigDecimal totalAmount;
    private BookingStatus bookingStatus;
    private Instant bookingTime;
}
