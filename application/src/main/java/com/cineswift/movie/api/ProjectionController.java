package com.cineswift.movie.api;

import com.cineswift.movie.api.dto.CreateProjectionRequest;
import com.cineswift.movie.api.dto.ProjectionResponse;
import com.cineswift.movie.api.dto.UpdateProjectionRequest;
import com.cineswift.movie.api.service.ProjectionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/projections")
@RequiredArgsConstructor
public class ProjectionController {

    private final ProjectionService projectionService;

    @PostMapping
    public ResponseEntity<ProjectionResponse> createProjection(@Valid @RequestBody CreateProjectionRequest request) {
        ProjectionResponse response = projectionService.createProjection(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{projectionId}")
    public ResponseEntity<ProjectionResponse> getProjectionById(
            @PathVariable Long projectionId,
            Authentication authentication) {
        ProjectionResponse response = projectionService.getProjectionById(projectionId, isAdmin(authentication));
        return ResponseEntity.ok(response);
    }

    @GetMapping
    public ResponseEntity<List<ProjectionResponse>> getAllProjections(Authentication authentication) {
        List<ProjectionResponse> response = projectionService.getAllProjections(isAdmin(authentication));
        return ResponseEntity.ok(response);
    }

    @PutMapping("/{projectionId}")
    public ResponseEntity<ProjectionResponse> updateProjection(
            @PathVariable Long projectionId,
            @Valid @RequestBody UpdateProjectionRequest request) {
        ProjectionResponse response = projectionService.updateProjection(projectionId, request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{projectionId}/deactivate")
    public ResponseEntity<Void> deactivateProjection(@PathVariable Long projectionId) {
        projectionService.deactivateProjection(projectionId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{projectionId}/reactivate")
    public ResponseEntity<ProjectionResponse> reactivateProjection(@PathVariable Long projectionId) {
        ProjectionResponse response = projectionService.reactivateProjection(projectionId);
        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{projectionId}")
    public ResponseEntity<Void> deleteProjection(@PathVariable Long projectionId) {
        projectionService.deleteProjection(projectionId);
        return ResponseEntity.noContent().build();
    }

    private boolean isAdmin(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }
}
