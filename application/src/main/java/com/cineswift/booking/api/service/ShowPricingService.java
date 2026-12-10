package com.cineswift.booking.api.service;

import com.cineswift.booking.api.dto.pricing.ReplaceShowPricingRequest;
import com.cineswift.booking.api.dto.pricing.ShowSectionPriceResponse;

import java.util.List;

public interface ShowPricingService {

    List<ShowSectionPriceResponse> getShowPricing(Long showId);

    List<ShowSectionPriceResponse> replaceShowPricing(
            Long showId,
            ReplaceShowPricingRequest request,
            Long authenticatedUserId,
            boolean isAdmin
    );
}

