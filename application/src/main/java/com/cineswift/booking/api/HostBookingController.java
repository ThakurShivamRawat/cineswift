package com.cineswift.booking.api;

import com.cineswift.booking.api.dto.booking.HostBookingResponse;
import com.cineswift.booking.api.dto.booking.ShowOccupancyResponse;
import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.api.service.HostBookingService;
import com.cineswift.common.dto.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/host")
@RequiredArgsConstructor
public class HostBookingController {

    private final HostBookingService hostBookingService;

    @GetMapping("/bookings")
    @PreAuthorize("hasRole('HOST')")
    public ResponseEntity<PageResponse<HostBookingResponse>> getHostBookings(
            @RequestParam(required = false) Long theatreId,
            @RequestParam(required = false) Long showId,
            @RequestParam(required = false) BookingStatus status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal Jwt jwt) {
        Long hostUserId = Long.valueOf(jwt.getSubject());
        return ResponseEntity.ok(hostBookingService.getHostBookings(
                hostUserId, theatreId, showId, status, fromDate, toDate, page, size));
    }

    @GetMapping("/shows/{showId}/occupancy")
    @PreAuthorize("hasAnyRole('HOST', 'ADMIN')")
    public ResponseEntity<ShowOccupancyResponse> getShowOccupancy(
            @PathVariable Long showId,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(jwt.getClaimAsString("role"));
        return ResponseEntity.ok(hostBookingService.getShowOccupancy(userId, showId, isAdmin));
    }
}
