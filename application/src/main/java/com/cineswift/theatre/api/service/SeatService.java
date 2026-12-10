package com.cineswift.theatre.api.service;

import com.cineswift.theatre.api.dto.CreateSeatRequest;
import com.cineswift.theatre.api.dto.SeatResponse;
import com.cineswift.theatre.api.dto.UpdateSeatRequest;

import java.util.List;

public interface SeatService {

    SeatResponse createSeat(Long sectionId, CreateSeatRequest request, Long authenticatedUserId, boolean isAdmin);

    SeatResponse getSeat(Long seatId);

    List<SeatResponse> getSeatsBySection(Long sectionId);

    SeatResponse updateSeat(Long seatId, UpdateSeatRequest request, Long authenticatedUserId, boolean isAdmin);

    void deactivateSeat(Long seatId, Long authenticatedUserId, boolean isAdmin);

    void deleteSeat(Long seatId, Long authenticatedUserId, boolean isAdmin);

    SeatResponse lockSeatForShare(Long seatId);

    SeatResponse reactivateSeat(Long seatId, Long authenticatedUserId, boolean isAdmin);

    SeatResponse reactivateSeat(Long seatId, Long adminUserId);

    SeatResponse restoreSeat(Long seatId, Long authenticatedAdminId);
}
