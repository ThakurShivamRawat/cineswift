package com.cineswift.theatre.api.dto;

import com.cineswift.theatre.api.model.SeatStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.time.Instant;

@Getter
@AllArgsConstructor
@Builder
public class SeatResponse {

    private Long seatId;
    private Long sectionId;
    private String rowName;
    private Integer seatPosition;
    private SeatStatus seatStatus;
    private Integer gridRow;
    private Integer gridCol;
    private Instant createdAt;
    private Instant updatedAt;
}
