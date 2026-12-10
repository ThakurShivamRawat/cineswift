package com.cineswift.booking.api.dto.hold;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateHoldRequest {

    @NotEmpty(message = "Seat IDs must not be empty")
    @Size(max = 10, message = "Maximum of 10 seats allowed per hold")
    private List<Long> seatIds;
}

