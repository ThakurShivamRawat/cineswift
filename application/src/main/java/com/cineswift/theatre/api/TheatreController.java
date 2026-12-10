package com.cineswift.theatre.api;

import com.cineswift.theatre.api.dto.CreateTheatreRequest;
import com.cineswift.theatre.api.dto.TheatreManagementResponse;
import com.cineswift.theatre.api.dto.TheatrePublicResponse;
import com.cineswift.theatre.api.dto.UpdateTheatreRequest;
import com.cineswift.theatre.api.exception.TheatreAccessDeniedException;
import com.cineswift.theatre.api.service.TheatreService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/theatres")
@RequiredArgsConstructor
public class TheatreController {

    private final TheatreService theatreService;

    @PostMapping
    public ResponseEntity<TheatreManagementResponse> createTheatre(
            @Valid @RequestBody CreateTheatreRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(jwt.getClaimAsString("role"));
        TheatreManagementResponse response = theatreService.createTheatre(request, userId, isAdmin);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/cities")
    public ResponseEntity<List<String>> getDistinctCities() {
        return ResponseEntity.ok(theatreService.getDistinctActiveCities());
    }

    @GetMapping("/nearby")
    public ResponseEntity<com.cineswift.common.dto.PageResponse<com.cineswift.theatre.api.dto.NearbyTheatreResponse>> getNearbyTheatres(
            @RequestParam double latitude,
            @RequestParam double longitude,
            @RequestParam(defaultValue = "10.0") double radiusKm,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) Integer limit,
            @RequestParam(required = false) Integer offset) {
        int effectivePage = page != null ? page : (offset != null && limit != null && limit > 0 ? offset / limit : 0);
        int effectiveSize = size != null ? size : (limit != null ? limit : 20);
        return ResponseEntity.ok(theatreService.getNearbyTheatres(latitude, longitude, radiusKm, effectivePage, effectiveSize));
    }

    @GetMapping
    public ResponseEntity<?> getTheatres(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String locality,
            @RequestParam(required = false) String pincode,
            @RequestParam(required = false) String status,
            @AuthenticationPrincipal Jwt jwt) {
        boolean hasFilter = (search != null && !search.trim().isEmpty())
                || (city != null && !city.trim().isEmpty())
                || (state != null && !state.trim().isEmpty())
                || (locality != null && !locality.trim().isEmpty())
                || (pincode != null && !pincode.trim().isEmpty())
                || (status != null && !status.trim().isEmpty());

        String role = jwt != null ? jwt.getClaimAsString("role") : null;

        if ("ADMIN".equals(role)) {
            if (!hasFilter) {
                return ResponseEntity.ok(theatreService.getAllTheatresForAdmin());
            }
            com.cineswift.theatre.api.model.TheatreStatus parsedStatus = null;
            if (status != null && !status.trim().isEmpty()) {
                parsedStatus = com.cineswift.theatre.api.model.TheatreStatus.valueOf(status.trim().toUpperCase());
            }
            return ResponseEntity.ok(theatreService.searchTheatresAdmin(search, city, state, locality, pincode, parsedStatus));
        }

        if ("HOST".equals(role)) {
            Long userId = Long.valueOf(jwt.getSubject());
            if (!hasFilter) {
                return ResponseEntity.ok(theatreService.getMyTheatres(userId));
            }
            com.cineswift.theatre.api.model.TheatreStatus parsedStatus = null;
            if (status != null && !status.trim().isEmpty()) {
                parsedStatus = com.cineswift.theatre.api.model.TheatreStatus.valueOf(status.trim().toUpperCase());
            }
            return ResponseEntity.ok(theatreService.searchTheatresHost(userId, search, city, state, locality, pincode, parsedStatus));
        }

        if (status != null && !status.trim().isEmpty() && !"ACTIVE".equalsIgnoreCase(status.trim())) {
            return ResponseEntity.ok(List.of());
        }

        if (!hasFilter) {
            return ResponseEntity.ok(theatreService.getAllActiveTheatres());
        }
        return ResponseEntity.ok(theatreService.searchTheatresPublic(search, city, state, locality, pincode));
    }

    @GetMapping("/mine")
    public ResponseEntity<List<TheatreManagementResponse>> getMyTheatres(@AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        return ResponseEntity.ok(theatreService.getMyTheatres(userId));
    }

    @GetMapping("/{theatreId}/schedule")
    public ResponseEntity<com.cineswift.theatre.api.dto.TheatreWeeklyScheduleResponse> getTheatreWeeklySchedule(
            @PathVariable Long theatreId,
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate weekStartDate,
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate date,
            @AuthenticationPrincipal Jwt jwt) {
        boolean isAdmin = jwt != null && "ADMIN".equals(jwt.getClaimAsString("role"));
        if (weekStartDate != null && date != null && !weekStartDate.equals(date)) {
            throw new IllegalArgumentException("weekStartDate and date parameters cannot differ");
        }
        java.time.LocalDate effectiveDate = weekStartDate != null ? weekStartDate : date;
        return ResponseEntity.ok(theatreService.getTheatreWeeklySchedule(theatreId, effectiveDate, isAdmin));
    }

    @GetMapping("/{theatreId}")
    public ResponseEntity<?> getTheatreById(
            @PathVariable Long theatreId,
            @AuthenticationPrincipal Jwt jwt) {
        String role = jwt != null ? jwt.getClaimAsString("role") : null;
        Long userId = jwt != null ? Long.valueOf(jwt.getSubject()) : null;
        boolean isAdmin = "ADMIN".equals(role);
        boolean isCustomer = role == null || "CUSTOMER".equals(role);

        if (isCustomer) {
            return ResponseEntity.ok(theatreService.getPublicTheatre(theatreId));
        }
        return ResponseEntity.ok(theatreService.getManagementTheatre(theatreId, userId, isAdmin));
    }

    @PutMapping("/{theatreId}")
    public ResponseEntity<TheatreManagementResponse> updateTheatre(
            @PathVariable Long theatreId,
            @Valid @RequestBody UpdateTheatreRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(jwt.getClaimAsString("role"));
        return ResponseEntity.ok(theatreService.updateTheatre(theatreId, request, userId, isAdmin));
    }

    @DeleteMapping("/{theatreId}")
    public ResponseEntity<Void> deleteTheatre(
            @PathVariable Long theatreId,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(jwt.getClaimAsString("role"));
        theatreService.deleteTheatre(theatreId, userId, isAdmin);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{theatreId}/deactivate")
    public ResponseEntity<Void> deactivateTheatre(
            @PathVariable Long theatreId,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(jwt.getClaimAsString("role"));
        theatreService.deactivateTheatre(theatreId, userId, isAdmin);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{theatreId}/reactivate")
    public ResponseEntity<TheatreManagementResponse> reactivateTheatre(
            @PathVariable Long theatreId,
            @AuthenticationPrincipal Jwt jwt) {
        String role = jwt.getClaimAsString("role");
        if (!"ADMIN".equals(role) && !"HOST".equals(role)) {
            throw new TheatreAccessDeniedException("Customers cannot reactivate theatres");
        }
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(role);
        return ResponseEntity.ok(theatreService.reactivateTheatre(theatreId, userId, isAdmin));
    }

    @PostMapping("/{theatreId}/restore")
    public ResponseEntity<TheatreManagementResponse> restoreTheatre(
            @PathVariable Long theatreId,
            @AuthenticationPrincipal Jwt jwt) {
        String role = jwt.getClaimAsString("role");
        if (!"ADMIN".equals(role)) {
            throw new TheatreAccessDeniedException("Only administrators can restore deleted theatres");
        }
        Long adminUserId = Long.valueOf(jwt.getSubject());
        return ResponseEntity.ok(theatreService.restoreTheatre(theatreId, adminUserId));
    }
}
