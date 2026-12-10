package com.cineswift.theatre.api;

import com.cineswift.theatre.api.dto.AuditoriumResponse;
import com.cineswift.theatre.api.dto.CreateSeatRequest;
import com.cineswift.theatre.api.dto.SeatResponse;
import com.cineswift.theatre.api.dto.SectionResponse;
import com.cineswift.theatre.api.dto.TheatreManagementResponse;
import com.cineswift.theatre.api.dto.UpdateSeatRequest;
import com.cineswift.theatre.api.exception.SeatNotFoundException;
import com.cineswift.theatre.api.exception.TheatreAccessDeniedException;
import com.cineswift.theatre.api.model.SeatStatus;
import com.cineswift.theatre.api.service.AuditoriumService;
import com.cineswift.theatre.api.service.SeatService;
import com.cineswift.theatre.api.service.SectionService;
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
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class SeatController {

    private final SeatService seatService;
    private final SectionService sectionService;
    private final AuditoriumService auditoriumService;
    private final TheatreService theatreService;

    @PostMapping("/api/sections/{sectionId}/seats")
    public ResponseEntity<SeatResponse> createSeat(
            @PathVariable Long sectionId,
            @Valid @RequestBody CreateSeatRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(jwt.getClaimAsString("role"));
        SeatResponse response = seatService.createSeat(sectionId, request, userId, isAdmin);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/api/sections/{sectionId}/seats")
    public ResponseEntity<List<SeatResponse>> getSeatsBySection(
            @PathVariable Long sectionId,
            @AuthenticationPrincipal Jwt jwt) {
        String role = jwt != null ? jwt.getClaimAsString("role") : null;
        Long userId = jwt != null ? Long.valueOf(jwt.getSubject()) : null;
        boolean isAdmin = "ADMIN".equals(role);

        List<SeatResponse> all = seatService.getSeatsBySection(sectionId);
        if (isAdmin) {
            return ResponseEntity.ok(all);
        }

        if ("HOST".equals(role)) {
            try {
                SectionResponse sec = sectionService.getSection(sectionId);
                AuditoriumResponse aud = auditoriumService.getAuditorium(sec.getAuditoriumId());
                TheatreManagementResponse theatre = theatreService.getManagementTheatre(aud.getTheatreId(), userId, false);
                if (theatre.getOwnerUserId().equals(userId)) {
                    return ResponseEntity.ok(all.stream()
                            .filter(s -> s.getSeatStatus() != SeatStatus.DELETED)
                            .toList());
                }
            } catch (Exception ignored) {
            }
        }

        return ResponseEntity.ok(all.stream()
                .filter(s -> s.getSeatStatus() == SeatStatus.ACTIVE)
                .toList());
    }

    @GetMapping("/api/seats/{seatId}")
    public ResponseEntity<SeatResponse> getSeatById(
            @PathVariable Long seatId,
            @AuthenticationPrincipal Jwt jwt) {
        SeatResponse seat = seatService.getSeat(seatId);
        String role = jwt != null ? jwt.getClaimAsString("role") : null;
        Long userId = jwt != null ? Long.valueOf(jwt.getSubject()) : null;
        boolean isAdmin = "ADMIN".equals(role);

        if (seat.getSeatStatus() == SeatStatus.DELETED) {
            if (!isAdmin) {
                throw new SeatNotFoundException(seatId);
            }
            return ResponseEntity.ok(seat);
        }

        if (seat.getSeatStatus() == SeatStatus.INACTIVE) {
            if (isAdmin) {
                return ResponseEntity.ok(seat);
            }
            if ("HOST".equals(role)) {
                try {
                    SectionResponse sec = sectionService.getSection(seat.getSectionId());
                    AuditoriumResponse aud = auditoriumService.getAuditorium(sec.getAuditoriumId());
                    TheatreManagementResponse theatre = theatreService.getManagementTheatre(aud.getTheatreId(), userId, false);
                    if (theatre.getOwnerUserId().equals(userId)) {
                        return ResponseEntity.ok(seat);
                    }
                } catch (Exception ignored) {
                }
            }
            throw new SeatNotFoundException(seatId);
        }

        return ResponseEntity.ok(seat);
    }

    @PutMapping("/api/seats/{seatId}")
    public ResponseEntity<SeatResponse> updateSeat(
            @PathVariable Long seatId,
            @Valid @RequestBody UpdateSeatRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(jwt.getClaimAsString("role"));
        return ResponseEntity.ok(seatService.updateSeat(seatId, request, userId, isAdmin));
    }

    @DeleteMapping("/api/seats/{seatId}")
    public ResponseEntity<Void> deleteSeat(
            @PathVariable Long seatId,
            @AuthenticationPrincipal Jwt jwt) {
        String role = jwt != null ? jwt.getClaimAsString("role") : null;
        if (!"ADMIN".equals(role)) {
            throw new TheatreAccessDeniedException("Only administrators can delete seats");
        }
        Long userId = Long.valueOf(jwt.getSubject());
        seatService.deleteSeat(seatId, userId, true);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/api/seats/{seatId}/deactivate")
    public ResponseEntity<Void> deactivateSeat(
            @PathVariable Long seatId,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(jwt.getClaimAsString("role"));
        seatService.deactivateSeat(seatId, userId, isAdmin);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/api/seats/{seatId}/reactivate")
    public ResponseEntity<SeatResponse> reactivateSeat(
            @PathVariable Long seatId,
            @AuthenticationPrincipal Jwt jwt) {
        String role = jwt != null ? jwt.getClaimAsString("role") : null;
        if (!"ADMIN".equals(role) && !"HOST".equals(role)) {
            throw new TheatreAccessDeniedException("Customers cannot reactivate seats");
        }
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(role);
        return ResponseEntity.ok(seatService.reactivateSeat(seatId, userId, isAdmin));
    }

    @PostMapping("/api/seats/{seatId}/restore")
    public ResponseEntity<SeatResponse> restoreSeat(
            @PathVariable Long seatId,
            @AuthenticationPrincipal Jwt jwt) {
        String role = jwt != null ? jwt.getClaimAsString("role") : null;
        if (!"ADMIN".equals(role)) {
            throw new TheatreAccessDeniedException("Only administrators can restore deleted seats");
        }
        Long adminUserId = Long.valueOf(jwt.getSubject());
        return ResponseEntity.ok(seatService.restoreSeat(seatId, adminUserId));
    }
}
