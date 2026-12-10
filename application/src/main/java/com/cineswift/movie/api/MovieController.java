package com.cineswift.movie.api;

import com.cineswift.common.dto.PageResponse;
import com.cineswift.movie.api.dto.CreateMovieRequest;
import com.cineswift.movie.api.dto.MovieResponse;
import com.cineswift.movie.api.dto.UpdateMovieRequest;
import com.cineswift.movie.api.model.MovieStatus;
import com.cineswift.movie.api.service.MovieService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/movies")
@RequiredArgsConstructor
public class MovieController {

    private final MovieService movieService;

    @PostMapping
    public ResponseEntity<MovieResponse> createMovie(@Valid @RequestBody CreateMovieRequest request) {
        MovieResponse response = movieService.createMovie(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{movieId}")
    public ResponseEntity<MovieResponse> getMovieById(
            @PathVariable Long movieId,
            Authentication authentication) {
        boolean admin = isAdmin(authentication);
        return ResponseEntity.ok(movieService.getPublicMovie(movieId, admin));
    }

    @GetMapping("/{movieId}/shows")
    public ResponseEntity<PageResponse<com.cineswift.movie.api.dto.MovieTheatreShowsResponse>> getMovieShows(
            @PathVariable Long movieId,
            @RequestParam(required = false) String city,
            @RequestParam(name = "date", required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate date,
            @RequestParam(name = "showDate", required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate showDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            Authentication authentication) {
        boolean admin = isAdmin(authentication);
        java.time.LocalDate effectiveDate = date != null ? date : showDate;
        return ResponseEntity.ok(movieService.getMovieShowsGroupedByTheatre(movieId, city, effectiveDate, page, size, admin));
    }

    @GetMapping
    public ResponseEntity<PageResponse<MovieResponse>> getMovies(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long genreId,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Long languageId,
            @RequestParam(required = false) Long certificateId,
            @RequestParam(required = false) Long projectionId,
            @RequestParam(defaultValue = "movieTitle") String sortBy,
            @RequestParam(defaultValue = "asc") String sortDir,
            Authentication authentication) {
        if (page < 0) {
            throw new IllegalArgumentException("Page index must not be negative");
        }
        if (size < 1 || size > 100) {
            throw new IllegalArgumentException("Page size must be between 1 and 100");
        }

        java.util.Set<String> allowedSortProps = java.util.Set.of("movietitle", "movieid", "createdat");
        if (sortBy == null || !allowedSortProps.contains(sortBy.trim().toLowerCase())) {
            throw new IllegalArgumentException("Invalid sort property: " + sortBy + ". Allowed: movieTitle, movieId, createdAt");
        }
        String direction = sortDir != null ? sortDir.trim().toUpperCase() : "";
        if (!direction.equals("ASC") && !direction.equals("DESC")) {
            throw new IllegalArgumentException("Invalid sort direction: " + sortDir + ". Allowed: ASC, DESC");
        }

        MovieStatus movieStatus = null;
        if (status != null && !status.isBlank()) {
            if ("ALL".equalsIgnoreCase(status.trim())) {
                movieStatus = null;
            } else {
                try {
                    movieStatus = MovieStatus.valueOf(status.trim().toUpperCase());
                } catch (IllegalArgumentException ex) {
                    throw new IllegalArgumentException("Invalid movie status: " + status + ". Permitted values: ACTIVE, INACTIVE, ALL");
                }
            }
        }

        boolean admin = isAdmin(authentication);

        String entityProp = switch (sortBy.trim().toLowerCase()) {
            case "movieid" -> "movieId";
            case "createdat" -> "createdAt";
            default -> "movieTitle";
        };

        return ResponseEntity.ok(movieService.getMovies(page, size, movieStatus, genreId, search, languageId, certificateId, projectionId, admin, entityProp, direction));
    }

    @PutMapping("/{movieId}")
    public ResponseEntity<MovieResponse> updateMovie(
            @PathVariable Long movieId,
            @Valid @RequestBody UpdateMovieRequest request) {
        return ResponseEntity.ok(movieService.updateMovie(movieId, request));
    }

    @DeleteMapping("/{movieId}")
    public ResponseEntity<Void> deleteMovie(@PathVariable Long movieId) {
        movieService.deleteMovie(movieId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{movieId}/deactivate")
    public ResponseEntity<Void> deactivateMovie(
            @PathVariable Long movieId,
            Authentication authentication) {
        if (!isAdmin(authentication)) {
            throw new AccessDeniedException("Only administrators can deactivate movies");
        }
        movieService.deactivateMovie(movieId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{movieId}/reactivate")
    public ResponseEntity<MovieResponse> reactivateMovie(
            @PathVariable Long movieId,
            Authentication authentication) {
        if (!isAdmin(authentication)) {
            throw new AccessDeniedException("Only administrators can reactivate movies");
        }
        return ResponseEntity.ok(movieService.reactivateMovie(movieId));
    }

    private boolean isAdmin(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }
}
