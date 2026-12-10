package com.cineswift.booking.api.dto.hold;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HoldSeatQuoteResponse {
    private Long seatId;
    private Long sectionId;
    private String price;
}
