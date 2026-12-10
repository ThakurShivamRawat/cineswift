package com.cineswift.booking.api.service;

import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.dto.booking.CancelBookingRequest;
import com.cineswift.booking.api.dto.booking.CreateBookingRequest;
import com.cineswift.booking.api.model.BookingStatus;

import java.util.List;

public interface BookingService {

    BookingResponse createBooking(Long showId, CreateBookingRequest request, Long authenticatedUserId);

    BookingResponse cancelBooking(Long bookingId, CancelBookingRequest request, Long authenticatedUserId, boolean isAdmin);

    BookingResponse getBooking(Long bookingId, Long authenticatedUserId, boolean isAdmin);

    BookingResponse getBookingById(Long bookingId);

    List<BookingResponse> getUserBookings(Long authenticatedUserId);

    List<BookingResponse> getUserBookings(Long authenticatedUserId, BookingStatus status, String timeline);

    com.cineswift.common.dto.PageResponse<BookingResponse> getUserBookingsPaged(
            Long authenticatedUserId, int page, int size, BookingStatus status, String timeline);

    com.cineswift.common.dto.PageResponse<BookingResponse> searchAdminBookings(
            String bookingReference,
            Long userId,
            Long showId,
            Long theatreId,
            BookingStatus status,
            java.time.LocalDate fromDate,
            java.time.LocalDate toDate,
            int page,
            int size);

    BookingResponse confirmBooking(Long bookingId);

    BookingResponse cancelExpiredBooking(Long bookingId);

    List<Long> getExpiredPendingBookingIds(java.time.Instant now, int limit);

    BookingResponse lockBookingForUpdate(Long bookingId);

    Long getBookingShowId(Long bookingId);

    boolean hasCustomerActivityForSchedule(Long scheduleId);

    boolean hasCustomerActivityForShow(Long showId);

    List<BookingResponse> getConfirmedBookingsForSchedule(Long scheduleId);

    List<BookingResponse> getBookingsByShowId(Long showId);

    boolean hasBlockingBookingsForMovie(Long movieId);

    boolean hasBlockingBookingsForMovieRelease(Long movieId, Long movieReleaseId);
}

