package com.cineswift.booking.api;

import com.cineswift.booking.api.dto.pricing.ReplaceShowPricingRequest;
import com.cineswift.booking.api.dto.pricing.ShowSectionPriceResponse;
import com.cineswift.booking.api.service.ShowPricingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class ShowPricingController {

    private final ShowPricingService showPricingService;

    @GetMapping("/api/shows/{showId}/pricing")
    public ResponseEntity<List<ShowSectionPriceResponse>> getShowPricing(@PathVariable Long showId) {
        List<ShowSectionPriceResponse> pricing = showPricingService.getShowPricing(showId);
        return ResponseEntity.ok(pricing);
    }

    @PutMapping("/api/shows/{showId}/pricing")
    public ResponseEntity<List<ShowSectionPriceResponse>> replaceShowPricing(
            @PathVariable Long showId,
            @Valid @RequestBody ReplaceShowPricingRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(jwt.getClaimAsString("role"));
        List<ShowSectionPriceResponse> updated = showPricingService.replaceShowPricing(showId, request, userId, isAdmin);
        return ResponseEntity.ok(updated);
    }

    @PatchMapping("/api/shows/{showId}/pricing")
    public ResponseEntity<List<ShowSectionPriceResponse>> patchShowPricing(
            @PathVariable Long showId,
            @Valid @RequestBody ReplaceShowPricingRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(jwt.getClaimAsString("role"));
        List<ShowSectionPriceResponse> updated = showPricingService.replaceShowPricing(showId, request, userId, isAdmin);
        return ResponseEntity.ok(updated);
    }
}

