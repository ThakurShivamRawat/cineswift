package com.cineswift.payment.api.gateway;

import com.cineswift.payment.api.model.PaymentOutcome;
import com.cineswift.payment.api.model.PaymentStatus;
import com.cineswift.payment.api.model.RefundStatus;

import java.math.BigDecimal;

public interface PaymentGateway {

    GatewayPaymentResult charge(String paymentReference, BigDecimal amount, String currency, PaymentOutcome outcome);

    GatewayRefundResult refund(String gatewayReference, BigDecimal amount, String currency);

    record GatewayPaymentResult(PaymentStatus status, String gatewayReference, String errorMessage) {}

    record GatewayRefundResult(RefundStatus status, String refundReference, String errorMessage) {}
}

