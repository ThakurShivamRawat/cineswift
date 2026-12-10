package com.cineswift.booking.api.dto.inventory;

import com.cineswift.booking.api.model.SeatAvailabilityStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SeatInventoryResponse {
    private Long seatId;
    private String rowName;
    private Integer seatPosition;
    private Integer gridRow;
    private Integer gridCol;
    private SeatAvailabilityStatus status;
}

