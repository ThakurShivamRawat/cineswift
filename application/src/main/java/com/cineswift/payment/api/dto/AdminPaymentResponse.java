package com.cineswift.payment.api.dto;

import com.cineswift.payment.api.model.PaymentStatus;
import com.cineswift.payment.api.model.RefundStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminPaymentResponse {
    private Long paymentId;
    private Long bookingId;
    private Long userId;
    private BigDecimal amount;
    private String currency;
    private String idempotencyKey;
    private PaymentStatus status;
    private RefundStatus refundStatus;
    private boolean appliedToBooking;
    private String gatewayReference;
    private String failureReason;
    private int automaticRefundAttempts;
    private int manualRefundAttempts;
    private Instant lastRefundAttemptAt;
    private String lastRefundFailureReason;
    private Long lastAdminRefundUserId;
    private Instant createdAt;
    private Instant updatedAt;
}
