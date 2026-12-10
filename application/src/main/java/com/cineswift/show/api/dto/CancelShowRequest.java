package com.cineswift.show.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CancelShowRequest {

    @NotBlank(message = "cancellationReason is required")
    @Size(max = 500, message = "cancellationReason must not exceed 500 characters")
    private String cancellationReason;
}
