package com.cineswift.booking.api;

import com.cineswift.booking.api.dto.hold.CreateHoldRequest;
import com.cineswift.booking.api.dto.hold.HoldDetailsResponse;
import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.booking.internal.model.HoldSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class HoldController {

    private final HoldService holdService;

    @PostMapping("/api/shows/{showId}/holds")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'HOST', 'ADMIN')")
    public ResponseEntity<HoldResponse> acquireHold(
            @PathVariable Long showId,
            @Valid @RequestBody CreateHoldRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        HoldResponse response = holdService.acquireHold(showId, userId, request.getSeatIds());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @DeleteMapping("/api/shows/{showId}/holds/{holdId}")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'HOST', 'ADMIN')")
    public ResponseEntity<Void> releaseHold(
            @PathVariable Long showId,
            @PathVariable String holdId,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        holdService.releaseHold(showId, holdId, userId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/shows/{showId}/holds/{holdId}")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'HOST', 'ADMIN')")
    public ResponseEntity<HoldDetailsResponse> getHoldSession(
            @PathVariable Long showId,
            @PathVariable String holdId,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        HoldSession session = holdService.getHoldSession(showId, holdId, userId);
        return ResponseEntity.ok(HoldDetailsResponse.from(session));
    }
}

