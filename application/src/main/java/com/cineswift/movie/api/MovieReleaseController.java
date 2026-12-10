package com.cineswift.movie.api;

import com.cineswift.movie.api.dto.CreateMovieReleaseRequest;
import com.cineswift.movie.api.dto.MovieReleaseResponse;
import com.cineswift.movie.api.dto.UpdateMovieReleaseRequest;
import com.cineswift.movie.api.service.MovieReleaseService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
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
@RequestMapping("/api/movies/{movieId}/releases")
@RequiredArgsConstructor
public class MovieReleaseController {

    private final MovieReleaseService movieReleaseService;

    @PostMapping
    public ResponseEntity<MovieReleaseResponse> createMovieRelease(
            @PathVariable Long movieId,
            @Valid @RequestBody CreateMovieReleaseRequest request,
            Authentication authentication) {
        MovieReleaseResponse response = movieReleaseService.createMovieRelease(movieId, request, isAdmin(authentication));
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{releaseId}")
    public ResponseEntity<MovieReleaseResponse> getMovieRelease(
            @PathVariable Long movieId,
            @PathVariable Long releaseId,
            Authentication authentication) {
        return ResponseEntity.ok(movieReleaseService.getMovieRelease(movieId, releaseId, isAdmin(authentication)));
    }

    @GetMapping
    public ResponseEntity<List<MovieReleaseResponse>> getReleasesForMovie(
            @PathVariable Long movieId,
            Authentication authentication) {
        return ResponseEntity.ok(movieReleaseService.getReleasesForMovie(movieId, isAdmin(authentication)));
    }

    @PutMapping("/{releaseId}")
    public ResponseEntity<MovieReleaseResponse> updateMovieRelease(
            @PathVariable Long movieId,
            @PathVariable Long releaseId,
            @Valid @RequestBody UpdateMovieReleaseRequest request,
            Authentication authentication) {
        return ResponseEntity.ok(movieReleaseService.updateMovieRelease(movieId, releaseId, request, isAdmin(authentication)));
    }

    @DeleteMapping("/{releaseId}")
    public ResponseEntity<Void> deleteMovieRelease(
            @PathVariable Long movieId,
            @PathVariable Long releaseId) {
        movieReleaseService.deleteMovieRelease(movieId, releaseId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{releaseId}/deactivate")
    public ResponseEntity<Void> deactivateMovieRelease(
            @PathVariable Long movieId,
            @PathVariable Long releaseId,
            Authentication authentication) {
        if (!isAdmin(authentication)) {
            throw new AccessDeniedException("Only administrators can deactivate movie releases");
        }
        movieReleaseService.deactivateMovieRelease(movieId, releaseId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{releaseId}/reactivate")
    public ResponseEntity<MovieReleaseResponse> reactivateMovieRelease(
            @PathVariable Long movieId,
            @PathVariable Long releaseId,
            Authentication authentication) {
        if (!isAdmin(authentication)) {
            throw new AccessDeniedException("Only administrators can reactivate movie releases");
        }
        return ResponseEntity.ok(movieReleaseService.reactivateMovieRelease(movieId, releaseId, true));
    }

    private boolean isAdmin(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }
}
