package com.cineswift.schedule.api.dto;

import com.cineswift.schedule.api.model.ScheduleDeactivationMode;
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
public class DeactivateScheduleRequest {

    @NotNull(message = "Deactivation mode is required")
    private ScheduleDeactivationMode mode;

    @Size(max = 500, message = "cancellationReason must not exceed 500 characters")
    private String cancellationReason;
}
