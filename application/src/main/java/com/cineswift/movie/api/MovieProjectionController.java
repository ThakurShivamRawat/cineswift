package com.cineswift.movie.api;

import com.cineswift.movie.api.dto.AddProjectionToMovieRequest;
import com.cineswift.movie.api.dto.ProjectionResponse;
import com.cineswift.movie.api.service.MovieProjectionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/movies/{movieId}/projections")
@RequiredArgsConstructor
public class MovieProjectionController {

    private final MovieProjectionService movieProjectionService;

    @PostMapping
    public ResponseEntity<ProjectionResponse> addProjectionToMovie(
            @PathVariable Long movieId,
            @Valid @RequestBody AddProjectionToMovieRequest request) {
        ProjectionResponse response = movieProjectionService.addProjectionToMovie(movieId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public ResponseEntity<List<ProjectionResponse>> getProjectionsForMovie(
            @PathVariable Long movieId,
            Authentication authentication) {
        List<ProjectionResponse> response = movieProjectionService.getProjectionsForMovie(movieId, isAdmin(authentication));
        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{projectionId}")
    public ResponseEntity<Void> removeProjectionFromMovie(
            @PathVariable Long movieId,
            @PathVariable Long projectionId) {
        movieProjectionService.removeProjectionFromMovie(movieId, projectionId);
        return ResponseEntity.noContent().build();
    }

    private boolean isAdmin(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }
}
