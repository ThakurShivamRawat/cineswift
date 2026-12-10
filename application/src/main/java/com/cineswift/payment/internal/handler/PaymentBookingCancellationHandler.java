package com.cineswift.payment.internal.handler;

import com.cineswift.booking.api.spi.BookingCancellationHandler;
import com.cineswift.payment.api.model.PaymentStatus;
import com.cineswift.payment.api.model.RefundStatus;
import com.cineswift.payment.internal.entity.Payment;
import com.cineswift.payment.internal.repository.PaymentRepository;
import com.cineswift.payment.internal.service.PaymentRefundWorker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

@Component
@Order(1)
@RequiredArgsConstructor
@Slf4j
public class PaymentBookingCancellationHandler implements BookingCancellationHandler {

    private final PaymentRepository paymentRepository;
    private final PaymentRefundWorker paymentRefundWorker;
    private final com.cineswift.common.observability.CineSwiftMetrics cineSwiftMetrics;

    @Override
    public void onBookingCancelled(Long bookingId) {
        if (bookingId == null) {
            return;
        }

        List<Payment> payments = paymentRepository.findByBookingIdOrderByPaymentIdAscForUpdate(bookingId);
        for (Payment payment : payments) {
            processPaymentCancellation(payment);
        }
    }

    @Override
    public void onBookingsCancelled(List<Long> bookingIds) {
        if (bookingIds == null || bookingIds.isEmpty()) {
            return;
        }

        // Lock all payments across the entire batch in global ascending payment_id order
        List<Payment> payments = paymentRepository.findByBookingIdInOrderByPaymentIdAscForUpdate(bookingIds);
        for (Payment payment : payments) {
            processPaymentCancellation(payment);
        }
    }

    private void processPaymentCancellation(Payment payment) {
        Long bookingId = payment.getBookingId();
        if (payment.getStatus() == PaymentStatus.INITIATED || payment.getStatus() == PaymentStatus.PENDING) {
            payment.setStatus(PaymentStatus.EXPIRED);
            payment.setFailureReason("Booking cancelled");
            paymentRepository.save(payment);
            cineSwiftMetrics.recordPaymentOutcomeCommitted("EXPIRED");
            log.info("Expired active payment attempt {} for cancelled booking {}", payment.getPaymentId(), bookingId);
        } else if (payment.getStatus() == PaymentStatus.SUCCEEDED && payment.isAppliedToBooking()) {
            // Mandatory invariant: Preserve appliedToBooking = true when refunding a settled payment
            payment.setRefundStatus(RefundStatus.REQUIRED);
            paymentRepository.save(payment);
            cineSwiftMetrics.recordPaymentRefundCommitted("cancellation", "required");
            log.info("Booking {} cancelled with applied payment {}. Preserved appliedToBooking=true, set refund_status=REQUIRED",
                    bookingId, payment.getPaymentId());

            final Long pid = payment.getPaymentId();
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        try {
                            paymentRefundWorker.claimAndProcessRefund(pid);
                        } catch (Exception ex) {
                            log.error("Failed to process immediate post-commit refund for payment {}", pid, ex);
                        }
                    }
                });
            } else {
                paymentRefundWorker.claimAndProcessRefund(pid);
            }
        }
    }
}
