package com.cineswift.booking.api.dto.settings;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateReservationSettingsRequest {

    @NotNull(message = "Hold duration must not be null")
    @Min(value = 1, message = "Hold duration must be positive")
    private Integer holdDurationSeconds;

    @NotNull(message = "Payment deadline must not be null")
    @Min(value = 1, message = "Payment deadline must be positive")
    private Integer paymentDeadlineSeconds;
}
