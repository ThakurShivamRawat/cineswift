package com.cineswift.theatre.api;

import com.cineswift.theatre.api.dto.AuditoriumResponse;
import com.cineswift.theatre.api.dto.CreateSectionRequest;
import com.cineswift.theatre.api.dto.SectionResponse;
import com.cineswift.theatre.api.dto.TheatreManagementResponse;
import com.cineswift.theatre.api.dto.UpdateSectionRequest;
import com.cineswift.theatre.api.exception.SectionNotFoundException;
import com.cineswift.theatre.api.exception.TheatreAccessDeniedException;
import com.cineswift.theatre.api.model.SectionStatus;
import com.cineswift.theatre.api.service.AuditoriumService;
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
public class SectionController {

    private final SectionService sectionService;
    private final AuditoriumService auditoriumService;
    private final TheatreService theatreService;

    @PostMapping("/api/auditoriums/{auditoriumId}/sections")
    public ResponseEntity<SectionResponse> createSection(
            @PathVariable Long auditoriumId,
            @Valid @RequestBody CreateSectionRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(jwt.getClaimAsString("role"));
        SectionResponse response = sectionService.createSection(auditoriumId, request, userId, isAdmin);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/api/auditoriums/{auditoriumId}/sections")
    public ResponseEntity<List<SectionResponse>> getSectionsByAuditorium(
            @PathVariable Long auditoriumId,
            @AuthenticationPrincipal Jwt jwt) {
        String role = jwt != null ? jwt.getClaimAsString("role") : null;
        Long userId = jwt != null ? Long.valueOf(jwt.getSubject()) : null;
        boolean isAdmin = "ADMIN".equals(role);

        List<SectionResponse> all = sectionService.getSectionsByAuditorium(auditoriumId);
        if (isAdmin) {
            return ResponseEntity.ok(all);
        }

        if ("HOST".equals(role)) {
            try {
                AuditoriumResponse aud = auditoriumService.getAuditorium(auditoriumId);
                TheatreManagementResponse theatre = theatreService.getManagementTheatre(aud.getTheatreId(), userId, false);
                if (theatre.getOwnerUserId().equals(userId)) {
                    return ResponseEntity.ok(all.stream()
                            .filter(s -> s.getSectionStatus() != SectionStatus.DELETED)
                            .toList());
                }
            } catch (Exception ignored) {
            }
        }

        return ResponseEntity.ok(all.stream()
                .filter(s -> s.getSectionStatus() == SectionStatus.ACTIVE)
                .toList());
    }

    @GetMapping("/api/sections/{sectionId}")
    public ResponseEntity<SectionResponse> getSectionById(
            @PathVariable Long sectionId,
            @AuthenticationPrincipal Jwt jwt) {
        SectionResponse section = sectionService.getSection(sectionId);
        String role = jwt != null ? jwt.getClaimAsString("role") : null;
        Long userId = jwt != null ? Long.valueOf(jwt.getSubject()) : null;
        boolean isAdmin = "ADMIN".equals(role);

        if (section.getSectionStatus() == SectionStatus.DELETED) {
            if (!isAdmin) {
                throw new SectionNotFoundException(sectionId);
            }
            return ResponseEntity.ok(section);
        }

        if (section.getSectionStatus() == SectionStatus.INACTIVE) {
            if (isAdmin) {
                return ResponseEntity.ok(section);
            }
            if ("HOST".equals(role)) {
                try {
                    AuditoriumResponse aud = auditoriumService.getAuditorium(section.getAuditoriumId());
                    TheatreManagementResponse theatre = theatreService.getManagementTheatre(aud.getTheatreId(), userId, false);
                    if (theatre.getOwnerUserId().equals(userId)) {
                        return ResponseEntity.ok(section);
                    }
                } catch (Exception ignored) {
                }
            }
            throw new SectionNotFoundException(sectionId);
        }

        return ResponseEntity.ok(section);
    }

    @PutMapping("/api/sections/{sectionId}")
    public ResponseEntity<SectionResponse> updateSection(
            @PathVariable Long sectionId,
            @Valid @RequestBody UpdateSectionRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(jwt.getClaimAsString("role"));
        return ResponseEntity.ok(sectionService.updateSection(sectionId, request, userId, isAdmin));
    }

    @DeleteMapping("/api/sections/{sectionId}")
    public ResponseEntity<Void> deleteSection(
            @PathVariable Long sectionId,
            @AuthenticationPrincipal Jwt jwt) {
        String role = jwt != null ? jwt.getClaimAsString("role") : null;
        if (!"ADMIN".equals(role)) {
            throw new TheatreAccessDeniedException("Only administrators can delete sections");
        }
        Long userId = Long.valueOf(jwt.getSubject());
        sectionService.deleteSection(sectionId, userId, true);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/api/sections/{sectionId}/deactivate")
    public ResponseEntity<Void> deactivateSection(
            @PathVariable Long sectionId,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(jwt.getClaimAsString("role"));
        sectionService.deactivateSection(sectionId, userId, isAdmin);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/api/sections/{sectionId}/reactivate")
    public ResponseEntity<SectionResponse> reactivateSection(
            @PathVariable Long sectionId,
            @AuthenticationPrincipal Jwt jwt) {
        String role = jwt != null ? jwt.getClaimAsString("role") : null;
        if (!"ADMIN".equals(role) && !"HOST".equals(role)) {
            throw new TheatreAccessDeniedException("Customers cannot reactivate sections");
        }
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(role);
        return ResponseEntity.ok(sectionService.reactivateSection(sectionId, userId, isAdmin));
    }

    @PostMapping("/api/sections/{sectionId}/restore")
    public ResponseEntity<SectionResponse> restoreSection(
            @PathVariable Long sectionId,
            @AuthenticationPrincipal Jwt jwt) {
        String role = jwt != null ? jwt.getClaimAsString("role") : null;
        if (!"ADMIN".equals(role)) {
            throw new TheatreAccessDeniedException("Only administrators can restore deleted sections");
        }
        Long adminUserId = Long.valueOf(jwt.getSubject());
        return ResponseEntity.ok(sectionService.restoreSection(sectionId, adminUserId));
    }
}
