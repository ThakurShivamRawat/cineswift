package com.cineswift.theatre.api.exception;

import com.cineswift.common.exception.ResourceNotFoundException;

public class SeatNotFoundException extends ResourceNotFoundException {

    public SeatNotFoundException(Long seatId) {
        super(String.format("Seat not found with id: %d", seatId));
    }

    public SeatNotFoundException(String message) {
        super(message);
    }
}
