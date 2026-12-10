package com.cineswift.movie.api;

import com.cineswift.movie.api.dto.CreateGenreRequest;
import com.cineswift.movie.api.dto.GenreResponse;
import com.cineswift.movie.api.dto.UpdateGenreRequest;
import com.cineswift.movie.api.service.GenreService;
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
@RequestMapping("/api/genres")
@RequiredArgsConstructor
public class GenreController {

    private final GenreService genreService;

    @PostMapping
    public ResponseEntity<GenreResponse> createGenre(@Valid @RequestBody CreateGenreRequest request) {
        GenreResponse response = genreService.createGenre(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{genreId}")
    public ResponseEntity<GenreResponse> getGenreById(
            @PathVariable Long genreId,
            Authentication authentication) {
        return ResponseEntity.ok(genreService.getGenreById(genreId, isAdmin(authentication)));
    }

    @GetMapping
    public ResponseEntity<List<GenreResponse>> getAllGenres(Authentication authentication) {
        return ResponseEntity.ok(genreService.getAllGenres(isAdmin(authentication)));
    }

    @PutMapping("/{genreId}")
    public ResponseEntity<GenreResponse> updateGenre(
            @PathVariable Long genreId,
            @Valid @RequestBody UpdateGenreRequest request) {
        return ResponseEntity.ok(genreService.updateGenre(genreId, request));
    }

    @PostMapping("/{genreId}/deactivate")
    public ResponseEntity<Void> deactivateGenre(@PathVariable Long genreId) {
        genreService.deactivateGenre(genreId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{genreId}/reactivate")
    public ResponseEntity<GenreResponse> reactivateGenre(@PathVariable Long genreId) {
        return ResponseEntity.ok(genreService.reactivateGenre(genreId));
    }

    @DeleteMapping("/{genreId}")
    public ResponseEntity<Void> deleteGenre(@PathVariable Long genreId) {
        genreService.deleteGenre(genreId);
        return ResponseEntity.noContent().build();
    }

    private boolean isAdmin(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }
}
