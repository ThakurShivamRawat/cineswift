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
public class CreateCertificateRequest {

    @NotBlank(message = "Certificate symbol is required")
    @Size(max = 50, message = "Certificate symbol must not exceed 50 characters")
    private String certificateSymbol;

    @Size(max = 255, message = "Certificate description must not exceed 255 characters")
    private String certificateDescription;
}
