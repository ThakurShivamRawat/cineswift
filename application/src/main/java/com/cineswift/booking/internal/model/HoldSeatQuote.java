package com.cineswift.booking.internal.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HoldSeatQuote {
    private Long seatId;
    private Long sectionId;
    private String price;
}

