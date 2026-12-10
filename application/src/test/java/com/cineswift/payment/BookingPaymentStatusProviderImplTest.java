package com.cineswift.payment;

import com.cineswift.booking.api.spi.BookingPaymentStatusProvider.PaymentStatusSummary;
import com.cineswift.payment.api.model.PaymentStatus;
import com.cineswift.payment.api.model.RefundStatus;
import com.cineswift.payment.internal.entity.Payment;
import com.cineswift.payment.internal.repository.PaymentRepository;
import com.cineswift.payment.internal.service.BookingPaymentStatusProviderImpl;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BookingPaymentStatusProviderImplTest {

    @Mock
    private PaymentRepository paymentRepository;

    @InjectMocks
    private BookingPaymentStatusProviderImpl provider;

    private Payment payment(long id, PaymentStatus status, boolean applied, RefundStatus refundStatus) {
        Payment p = Payment.builder()
                .bookingId(100L)
                .userId(10L)
                .amount(new BigDecimal("350.00"))
                .currency("INR")
                .idempotencyKey("key-" + id)
                .status(status)
                .appliedToBooking(applied)
                .refundStatus(refundStatus)
                .build();
        p.setPaymentId(id);
        return p;
    }

    @Test
    @DisplayName("Null or payment-less booking returns null paymentStatus and NONE refundStatus")
    void returnsEmptySummaryWhenNoPayments() {
        PaymentStatusSummary nullSummary = provider.getPaymentStatusSummary(null);
        assertThat(nullSummary.paymentStatus()).isNull();
        assertThat(nullSummary.refundStatus()).isEqualTo(RefundStatus.NONE);

        when(paymentRepository.findByBookingIdOrderByPaymentIdAsc(100L)).thenReturn(List.of());
        PaymentStatusSummary emptySummary = provider.getPaymentStatusSummary(100L);
        assertThat(emptySummary.paymentStatus()).isNull();
        assertThat(emptySummary.refundStatus()).isEqualTo(RefundStatus.NONE);
    }

    @Test
    @DisplayName("Refund priority strictly resolves REQUIRED > FAILED > COMPLETED > NONE across multiple attempts")
    void aggregatesMixedAttemptsWithRefundPriorityOrder() {
        // Attempt 1 FAILED (NONE), Attempt 2 SUCCEEDED/COMPLETED, Attempt 3 SUCCEEDED/REQUIRED -> SUCCEEDED + REQUIRED
        when(paymentRepository.findByBookingIdOrderByPaymentIdAsc(100L)).thenReturn(List.of(
                payment(1L, PaymentStatus.FAILED, false, RefundStatus.NONE),
                payment(2L, PaymentStatus.SUCCEEDED, true, RefundStatus.COMPLETED),
                payment(3L, PaymentStatus.SUCCEEDED, false, RefundStatus.REQUIRED)
        ));
        PaymentStatusSummary reqSummary = provider.getPaymentStatusSummary(100L);
        assertThat(reqSummary.paymentStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(reqSummary.refundStatus()).isEqualTo(RefundStatus.REQUIRED);

        // Attempt 1 FAILED (NONE), Attempt 2 SUCCEEDED/COMPLETED, Attempt 3 SUCCEEDED/FAILED -> SUCCEEDED + FAILED
        when(paymentRepository.findByBookingIdOrderByPaymentIdAsc(100L)).thenReturn(List.of(
                payment(1L, PaymentStatus.FAILED, false, RefundStatus.NONE),
                payment(2L, PaymentStatus.SUCCEEDED, true, RefundStatus.COMPLETED),
                payment(3L, PaymentStatus.SUCCEEDED, false, RefundStatus.FAILED)
        ));
        PaymentStatusSummary failedSummary = provider.getPaymentStatusSummary(100L);
        assertThat(failedSummary.paymentStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(failedSummary.refundStatus()).isEqualTo(RefundStatus.FAILED);

        // Attempt 1 FAILED (NONE), Attempt 2 SUCCEEDED/COMPLETED -> SUCCEEDED + COMPLETED
        when(paymentRepository.findByBookingIdOrderByPaymentIdAsc(100L)).thenReturn(List.of(
                payment(1L, PaymentStatus.FAILED, false, RefundStatus.NONE),
                payment(2L, PaymentStatus.SUCCEEDED, true, RefundStatus.COMPLETED)
        ));
        PaymentStatusSummary completedSummary = provider.getPaymentStatusSummary(100L);
        assertThat(completedSummary.paymentStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(completedSummary.refundStatus()).isEqualTo(RefundStatus.COMPLETED);
    }

    @Test
    @DisplayName("Unpaid mixed attempts return status of latest attempt and NONE refundStatus")
    void unpaidMixedAttemptsReturnLatestAttemptStatus() {
        when(paymentRepository.findByBookingIdOrderByPaymentIdAsc(100L)).thenReturn(List.of(
                payment(1L, PaymentStatus.FAILED, false, RefundStatus.NONE),
                payment(2L, PaymentStatus.EXPIRED, false, RefundStatus.NONE)
        ));
        PaymentStatusSummary summary = provider.getPaymentStatusSummary(100L);
        assertThat(summary.paymentStatus()).isEqualTo(PaymentStatus.EXPIRED);
        assertThat(summary.refundStatus()).isEqualTo(RefundStatus.NONE);
    }
}
