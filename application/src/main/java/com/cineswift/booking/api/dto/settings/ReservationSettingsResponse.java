package com.cineswift.booking.api.dto.settings;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReservationSettingsResponse {
    private int holdDurationSeconds;
    private int paymentDeadlineSeconds;
    private Instant updatedAt;
    private Long updatedByUserId;
}
