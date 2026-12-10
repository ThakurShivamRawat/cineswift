package com.cineswift.movie.api;

import com.cineswift.movie.api.dto.AdminMoviePosterResponse;
import com.cineswift.movie.api.service.MoviePosterService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/movies/{movieId}/posters")
@RequiredArgsConstructor
public class MoviePosterController {

    private final MoviePosterService moviePosterService;

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<AdminMoviePosterResponse> uploadPoster(
            @PathVariable Long movieId,
            @RequestParam("file") MultipartFile file) {
        AdminMoviePosterResponse response = moviePosterService.uploadPoster(movieId, file);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PutMapping("/{posterId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<AdminMoviePosterResponse> replacePoster(
            @PathVariable Long movieId,
            @PathVariable Long posterId,
            @RequestParam("file") MultipartFile file) {
        AdminMoviePosterResponse response = moviePosterService.replacePoster(movieId, posterId, file);
        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{posterId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> deletePoster(
            @PathVariable Long movieId,
            @PathVariable Long posterId) {
        moviePosterService.deletePoster(movieId, posterId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<AdminMoviePosterResponse>> getPosters(
            @PathVariable Long movieId) {
        List<AdminMoviePosterResponse> response = moviePosterService.getPosters(movieId);
        return ResponseEntity.ok(response);
    }
}
