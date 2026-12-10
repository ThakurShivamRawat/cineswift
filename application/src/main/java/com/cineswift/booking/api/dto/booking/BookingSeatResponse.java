package com.cineswift.booking.api.dto.booking;

import com.cineswift.booking.api.model.BookingSeatStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BookingSeatResponse {
    private Long bookingSeatId;
    private Long seatId;
    private Long sectionId;
    private BigDecimal price;
    private BookingSeatStatus seatStatus;
    private String rowName;
    private Integer seatPosition;
    private String sectionName;
    private String seatLabel;
}

