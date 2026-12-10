package com.cineswift.booking.api.dto.pricing;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReplaceShowPricingRequest {

    @NotEmpty(message = "Pricing sections list must not be empty")
    @Valid
    @JsonAlias({"prices", "sections"})
    private List<SectionPriceItemRequest> sections;
}

