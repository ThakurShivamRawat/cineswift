package com.cineswift.payment.api.dto;

import com.cineswift.payment.api.model.PaymentOutcome;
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
public class SimulatePaymentRequest {

    @NotNull(message = "Outcome must not be null")
    private PaymentOutcome outcome;

    @Size(max = 255, message = "Failure reason must not exceed 255 characters")
    private String reason;
}

