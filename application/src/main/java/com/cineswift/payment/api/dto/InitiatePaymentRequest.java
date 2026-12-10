package com.cineswift.payment.api.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InitiatePaymentRequest {

    @NotNull(message = "Booking ID must not be null")
    private Long bookingId;

    @Size(max = 64, message = "Idempotency key must not exceed 64 characters")
    private String idempotencyKey;
}

