package com.cineswift.booking.internal.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HoldSession {
    private String holdId;
    private Long userId;
    private Long showId;
    private String status;
    private List<Long> seatIds;
    private List<HoldSeatQuote> quotes;
    private String totalAmount;
    private Long expiresAt;
}

