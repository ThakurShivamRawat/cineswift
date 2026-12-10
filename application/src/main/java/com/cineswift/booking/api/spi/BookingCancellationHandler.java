package com.cineswift.booking.api.spi;

import java.util.List;

public interface BookingCancellationHandler {
    void onBookingCancelled(Long bookingId);

    default void onBookingsCancelled(List<Long> bookingIds) {
        if (bookingIds != null) {
            for (Long bookingId : bookingIds) {
                onBookingCancelled(bookingId);
            }
        }
    }
}
