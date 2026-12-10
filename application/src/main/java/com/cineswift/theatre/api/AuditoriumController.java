package com.cineswift.theatre.api;

import com.cineswift.theatre.api.dto.AuditoriumResponse;
import com.cineswift.theatre.api.dto.CreateAuditoriumRequest;
import com.cineswift.theatre.api.dto.TheatreManagementResponse;
import com.cineswift.theatre.api.dto.UpdateAuditoriumRequest;
import com.cineswift.theatre.api.exception.AuditoriumNotFoundException;
import com.cineswift.theatre.api.exception.TheatreAccessDeniedException;
import com.cineswift.theatre.api.model.AuditoriumStatus;
import com.cineswift.theatre.api.service.AuditoriumService;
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
public class AuditoriumController {

    private final AuditoriumService auditoriumService;
    private final TheatreService theatreService;

    @PostMapping("/api/theatres/{theatreId}/auditoriums")
    public ResponseEntity<AuditoriumResponse> createAuditorium(
            @PathVariable Long theatreId,
            @Valid @RequestBody CreateAuditoriumRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(jwt.getClaimAsString("role"));
        AuditoriumResponse response = auditoriumService.createAuditorium(theatreId, request, userId, isAdmin);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/api/theatres/{theatreId}/auditoriums")
    public ResponseEntity<List<AuditoriumResponse>> getAuditoriumsByTheatre(
            @PathVariable Long theatreId,
            @AuthenticationPrincipal Jwt jwt) {
        String role = jwt != null ? jwt.getClaimAsString("role") : null;
        Long userId = jwt != null ? Long.valueOf(jwt.getSubject()) : null;
        boolean isAdmin = "ADMIN".equals(role);

        List<AuditoriumResponse> all = auditoriumService.getAuditoriumsByTheatre(theatreId);
        if (isAdmin) {
            return ResponseEntity.ok(all);
        }

        if ("HOST".equals(role)) {
            try {
                TheatreManagementResponse theatre = theatreService.getManagementTheatre(theatreId, userId, false);
                if (theatre.getOwnerUserId().equals(userId)) {
                    return ResponseEntity.ok(all.stream()
                            .filter(a -> a.getAuditoriumStatus() != AuditoriumStatus.DELETED)
                            .toList());
                }
            } catch (Exception ignored) {
            }
        }

        return ResponseEntity.ok(all.stream()
                .filter(a -> a.getAuditoriumStatus() == AuditoriumStatus.ACTIVE)
                .toList());
    }

    @GetMapping("/api/auditoriums/{auditoriumId}")
    public ResponseEntity<AuditoriumResponse> getAuditoriumById(
            @PathVariable Long auditoriumId,
            @AuthenticationPrincipal Jwt jwt) {
        AuditoriumResponse auditorium = auditoriumService.getAuditorium(auditoriumId);
        String role = jwt != null ? jwt.getClaimAsString("role") : null;
        Long userId = jwt != null ? Long.valueOf(jwt.getSubject()) : null;
        boolean isAdmin = "ADMIN".equals(role);

        if (auditorium.getAuditoriumStatus() == AuditoriumStatus.DELETED) {
            if (!isAdmin) {
                throw new AuditoriumNotFoundException(auditoriumId);
            }
            return ResponseEntity.ok(auditorium);
        }

        if (auditorium.getAuditoriumStatus() == AuditoriumStatus.INACTIVE) {
            if (isAdmin) {
                return ResponseEntity.ok(auditorium);
            }
            if ("HOST".equals(role)) {
                try {
                    TheatreManagementResponse theatre = theatreService.getManagementTheatre(auditorium.getTheatreId(), userId, false);
                    if (theatre.getOwnerUserId().equals(userId)) {
                        return ResponseEntity.ok(auditorium);
                    }
                } catch (Exception ignored) {
                }
            }
            throw new AuditoriumNotFoundException(auditoriumId);
        }

        return ResponseEntity.ok(auditorium);
    }

    @PutMapping("/api/auditoriums/{auditoriumId}")
    public ResponseEntity<AuditoriumResponse> updateAuditorium(
            @PathVariable Long auditoriumId,
            @Valid @RequestBody UpdateAuditoriumRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(jwt.getClaimAsString("role"));
        return ResponseEntity.ok(auditoriumService.updateAuditorium(auditoriumId, request, userId, isAdmin));
    }

    @DeleteMapping("/api/auditoriums/{auditoriumId}")
    public ResponseEntity<Void> deleteAuditorium(
            @PathVariable Long auditoriumId,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(jwt.getClaimAsString("role"));
        auditoriumService.deleteAuditorium(auditoriumId, userId, isAdmin);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/api/auditoriums/{auditoriumId}/deactivate")
    public ResponseEntity<Void> deactivateAuditorium(
            @PathVariable Long auditoriumId,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(jwt.getClaimAsString("role"));
        auditoriumService.deactivateAuditorium(auditoriumId, userId, isAdmin);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/api/auditoriums/{auditoriumId}/reactivate")
    public ResponseEntity<AuditoriumResponse> reactivateAuditorium(
            @PathVariable Long auditoriumId,
            @AuthenticationPrincipal Jwt jwt) {
        String role = jwt.getClaimAsString("role");
        if (!"ADMIN".equals(role) && !"HOST".equals(role)) {
            throw new TheatreAccessDeniedException("Customers cannot reactivate auditoriums");
        }
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(role);
        return ResponseEntity.ok(auditoriumService.reactivateAuditorium(auditoriumId, userId, isAdmin));
    }

    @PostMapping("/api/auditoriums/{auditoriumId}/restore")
    public ResponseEntity<AuditoriumResponse> restoreAuditorium(
            @PathVariable Long auditoriumId,
            @AuthenticationPrincipal Jwt jwt) {
        String role = jwt.getClaimAsString("role");
        if (!"ADMIN".equals(role)) {
            throw new TheatreAccessDeniedException("Only administrators can restore deleted auditoriums");
        }
        Long adminUserId = Long.valueOf(jwt.getSubject());
        return ResponseEntity.ok(auditoriumService.restoreAuditorium(auditoriumId, adminUserId));
    }
}
