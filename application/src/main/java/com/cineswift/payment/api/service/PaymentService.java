package com.cineswift.payment.api.service;

import com.cineswift.payment.api.dto.AdminPaymentResponse;
import com.cineswift.payment.api.dto.InitiatePaymentRequest;
import com.cineswift.payment.api.dto.PaymentResponse;
import com.cineswift.payment.api.dto.SimulatePaymentRequest;

import java.util.List;

public interface PaymentService {

    PaymentResponse initiatePayment(InitiatePaymentRequest request, Long authenticatedUserId, String idempotencyKeyHeader);

    PaymentResponse getPayment(Long paymentId, Long authenticatedUserId, boolean isAdmin);

    PaymentResponse getPaymentById(Long paymentId);

    List<PaymentResponse> getPaymentsForBooking(Long bookingId, Long authenticatedUserId, boolean isAdmin);

    PaymentResponse simulatePaymentOutcome(Long paymentId, SimulatePaymentRequest request, Long authenticatedUserId, boolean isAdmin);

    default PaymentResponse simulatePaymentOutcome(Long paymentId, SimulatePaymentRequest request, Long authenticatedUserId) {
        return simulatePaymentOutcome(paymentId, request, authenticatedUserId, false);
    }

    AdminPaymentResponse retryRefund(Long paymentId, Long adminUserId);

    com.cineswift.common.dto.PageResponse<AdminPaymentResponse> searchAdminPayments(
            Long bookingId,
            Long userId,
            com.cineswift.payment.api.model.PaymentStatus status,
            com.cineswift.payment.api.model.RefundStatus refundStatus,
            boolean failedRefundsOnly,
            int page,
            int size);
}

