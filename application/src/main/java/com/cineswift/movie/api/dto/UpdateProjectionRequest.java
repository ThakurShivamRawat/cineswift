package com.cineswift.movie.api.dto;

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
public class UpdateProjectionRequest {

    @NotBlank(message = "Projection name is required")
    @Size(max = 100, message = "Projection name must not exceed 100 characters")
    private String projectionName;
}
