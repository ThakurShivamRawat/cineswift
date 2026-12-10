package com.cineswift.booking.api.dto.inventory;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SectionInventoryResponse {
    private Long sectionId;
    private String sectionName;
    private BigDecimal price;
    private List<SeatInventoryResponse> seats;
}

