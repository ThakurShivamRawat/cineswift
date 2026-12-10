package com.cineswift.booking.api;

import com.cineswift.booking.api.dto.settings.ReservationSettingsResponse;
import com.cineswift.booking.api.dto.settings.UpdateReservationSettingsRequest;
import com.cineswift.booking.api.service.ReservationSettingsService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/reservation-settings")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class ReservationSettingsController {

    private final ReservationSettingsService reservationSettingsService;

    @GetMapping
    public ResponseEntity<ReservationSettingsResponse> getSettings() {
        return ResponseEntity.ok(reservationSettingsService.getSettings());
    }

    @PutMapping
    public ResponseEntity<ReservationSettingsResponse> updateSettings(
            @Valid @RequestBody UpdateReservationSettingsRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        Long adminUserId = Long.valueOf(jwt.getSubject());
        ReservationSettingsResponse response = reservationSettingsService.updateSettings(request, adminUserId);
        return ResponseEntity.ok(response);
    }
}
