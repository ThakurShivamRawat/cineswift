package com.cineswift.booking.api.dto.hold;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SeatQuoteResponse {
    private Long seatId;
    private Long sectionId;
    private BigDecimal price;
}

