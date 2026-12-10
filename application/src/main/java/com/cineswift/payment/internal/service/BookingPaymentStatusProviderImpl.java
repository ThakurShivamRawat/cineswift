package com.cineswift.payment.internal.service;

import com.cineswift.booking.api.spi.BookingPaymentStatusProvider;
import com.cineswift.payment.api.model.PaymentStatus;
import com.cineswift.payment.api.model.RefundStatus;
import com.cineswift.payment.internal.entity.Payment;
import com.cineswift.payment.internal.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class BookingPaymentStatusProviderImpl implements BookingPaymentStatusProvider {

    private final PaymentRepository paymentRepository;

    @Override
    public PaymentStatusSummary getPaymentStatusSummary(Long bookingId) {
        if (bookingId == null) {
            return new PaymentStatusSummary(null, RefundStatus.NONE);
        }

        List<Payment> payments = paymentRepository.findByBookingIdOrderByPaymentIdAsc(bookingId);
        if (payments.isEmpty()) {
            return new PaymentStatusSummary(null, RefundStatus.NONE);
        }

        // 1. Locate applied or successful payment
        Payment appliedPayment = payments.stream()
                .filter(p -> p.isAppliedToBooking() || p.getStatus() == PaymentStatus.SUCCEEDED)
                .findFirst()
                .orElse(null);

        // 2. Aggregate refund status across entire history
        // Priority: REQUIRED > FAILED > COMPLETED > NONE
        RefundStatus aggregatedRefundStatus = RefundStatus.NONE;
        if (appliedPayment != null || payments.stream().anyMatch(p -> p.getRefundStatus() != RefundStatus.NONE)) {
            boolean hasRequired = payments.stream().anyMatch(p -> p.getRefundStatus() == RefundStatus.REQUIRED);
            boolean hasFailed = payments.stream().anyMatch(p -> p.getRefundStatus() == RefundStatus.FAILED);
            boolean hasCompleted = payments.stream().anyMatch(p -> p.getRefundStatus() == RefundStatus.COMPLETED);

            if (hasRequired) {
                aggregatedRefundStatus = RefundStatus.REQUIRED;
            } else if (hasFailed) {
                aggregatedRefundStatus = RefundStatus.FAILED;
            } else if (hasCompleted) {
                aggregatedRefundStatus = RefundStatus.COMPLETED;
            }
        }

        // 3. Payment status: SUCCEEDED if applied/successful payment exists; otherwise status of most recent attempt
        PaymentStatus aggregatedPaymentStatus;
        if (appliedPayment != null) {
            aggregatedPaymentStatus = PaymentStatus.SUCCEEDED;
        } else {
            aggregatedPaymentStatus = payments.get(payments.size() - 1).getStatus();
        }

        return new PaymentStatusSummary(aggregatedPaymentStatus, aggregatedRefundStatus);
    }
}
