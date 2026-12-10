package com.cineswift.payment.internal.gateway;

import com.cineswift.payment.api.gateway.PaymentGateway;
import com.cineswift.payment.api.model.PaymentOutcome;
import com.cineswift.payment.api.model.PaymentStatus;
import com.cineswift.payment.api.model.RefundStatus;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.UUID;

@Component
@RequiredArgsConstructor
@Slf4j
public class MockPaymentGateway implements PaymentGateway {

    private final Environment environment;
    private volatile boolean simulateRefundFailure = false;
    private volatile String simulatedFailureReason = "Simulated gateway refund failure";

    public void setSimulateRefundFailure(boolean simulateRefundFailure) {
        this.simulateRefundFailure = simulateRefundFailure;
    }

    public void setSimulatedFailureReason(String reason) {
        this.simulatedFailureReason = reason;
    }

    public void reset() {
        this.simulateRefundFailure = false;
        this.simulatedFailureReason = "Simulated gateway refund failure";
    }

    @PostConstruct
    public void validateProfile() {
        String[] activeProfiles = environment.getActiveProfiles();
        boolean isProd = Arrays.stream(activeProfiles)
                .anyMatch(p -> p.equalsIgnoreCase("prod") || p.equalsIgnoreCase("production"));
        if (isProd) {
            throw new IllegalStateException("FATAL: MockPaymentGateway cannot be loaded in production profile! Configure a production gateway.");
        }
        log.info("MockPaymentGateway initialized successfully for non-production environment.");
    }

    @Override
    public GatewayPaymentResult charge(String paymentReference, BigDecimal amount, String currency, PaymentOutcome outcome) {
        String gatewayRef = "MOCK-GW-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();

        if (outcome == null) {
            outcome = PaymentOutcome.SUCCESS;
        }

        return switch (outcome) {
            case SUCCESS -> new GatewayPaymentResult(PaymentStatus.SUCCEEDED, gatewayRef, null);
            case FAILURE -> new GatewayPaymentResult(PaymentStatus.FAILED, gatewayRef, "Declined by issuing bank (Mock)");
            case PENDING -> new GatewayPaymentResult(PaymentStatus.PENDING, gatewayRef, null);
            case EXPIRED -> new GatewayPaymentResult(PaymentStatus.EXPIRED, gatewayRef, "Payment window expired (Mock)");
        };
    }

    @Override
    public GatewayRefundResult refund(String gatewayReference, BigDecimal amount, String currency) {
        if (simulateRefundFailure) {
            log.warn("Mock payment gateway simulating refund failure for transaction {}", gatewayReference);
            return new GatewayRefundResult(RefundStatus.FAILED, null, simulatedFailureReason);
        }
        String refundRef = "MOCK-RFD-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
        log.info("Mock payment gateway processed refund of {} {} for transaction {}", amount, currency, gatewayReference);
        return new GatewayRefundResult(RefundStatus.COMPLETED, refundRef, null);
    }
}

