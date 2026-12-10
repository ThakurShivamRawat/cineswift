package com.cineswift.booking.api.dto.booking;

import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.payment.api.model.PaymentStatus;
import com.cineswift.payment.api.model.RefundStatus;
import com.cineswift.show.api.model.ShowStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BookingResponse {
    private Long bookingId;
    private String bookingReference;
    private String holdId;
    private Long userId;
    private Long showId;
    private BookingStatus bookingStatus;
    private Instant paymentDeadline;
    private String cancellationReason;
    private BigDecimal totalAmount;
    private Instant bookingTime;
    private List<BookingSeatResponse> seats;
    private ShowStatus showStatus;
    private PaymentStatus paymentStatus;
    private RefundStatus refundStatus;
    private Boolean canCancel;
}

