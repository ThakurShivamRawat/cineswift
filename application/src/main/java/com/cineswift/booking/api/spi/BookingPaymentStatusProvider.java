package com.cineswift.booking.api.spi;

import com.cineswift.payment.api.model.PaymentStatus;
import com.cineswift.payment.api.model.RefundStatus;

public interface BookingPaymentStatusProvider {

    record PaymentStatusSummary(PaymentStatus paymentStatus, RefundStatus refundStatus) {}

    PaymentStatusSummary getPaymentStatusSummary(Long bookingId);
}
