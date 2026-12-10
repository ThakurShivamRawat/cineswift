package com.cineswift.booking.api.dto.booking;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ShowOccupancyResponse {

    private Long showId;
    private int totalSeats;
    private int eligibleCapacity;
    private int bookedSeats;
    private int heldSeats;
    private int availableSeats;
    private int inactiveSeats;
    private double occupancyPercentage;
}
