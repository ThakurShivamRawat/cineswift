package com.cineswift.booking.api.dto.hold;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HoldResponse {
    private String holdId;
    private Long showId;
    private Long userId;
    private List<Long> seatIds;
    private List<SeatQuoteResponse> quotes;
    private BigDecimal totalAmount;
    private Instant expiresAt;
}

