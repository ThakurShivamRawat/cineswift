package com.cineswift.booking.api.service;

import com.cineswift.booking.api.dto.booking.HostBookingResponse;
import com.cineswift.booking.api.dto.booking.ShowOccupancyResponse;
import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.common.dto.PageResponse;

import java.time.LocalDate;

public interface HostBookingService {

    PageResponse<HostBookingResponse> getHostBookings(
            Long hostUserId,
            Long theatreId,
            Long showId,
            BookingStatus status,
            LocalDate fromDate,
            LocalDate toDate,
            int page,
            int size);

    ShowOccupancyResponse getShowOccupancy(Long authenticatedUserId, Long showId, boolean isAdmin);
}
