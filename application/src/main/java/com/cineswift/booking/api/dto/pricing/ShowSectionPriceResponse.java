package com.cineswift.booking.api.dto.pricing;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ShowSectionPriceResponse {

    private Long priceId;
    private Long showId;
    private Long sectionId;
    private String sectionName;
    private BigDecimal price;
    private Instant createdAt;
    private Instant updatedAt;
}

