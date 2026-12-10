package com.cineswift.movie.api;

import com.cineswift.movie.api.dto.CreateLanguageRequest;
import com.cineswift.movie.api.dto.LanguageResponse;
import com.cineswift.movie.api.dto.UpdateLanguageRequest;
import com.cineswift.movie.api.service.LanguageService;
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
@RequestMapping("/api/languages")
@RequiredArgsConstructor
public class LanguageController {

    private final LanguageService languageService;

    @PostMapping
    public ResponseEntity<LanguageResponse> createLanguage(@Valid @RequestBody CreateLanguageRequest request) {
        LanguageResponse response = languageService.createLanguage(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{languageId}")
    public ResponseEntity<LanguageResponse> getLanguageById(
            @PathVariable Long languageId,
            Authentication authentication) {
        return ResponseEntity.ok(languageService.getLanguageById(languageId, isAdmin(authentication)));
    }

    @GetMapping
    public ResponseEntity<List<LanguageResponse>> getAllLanguages(Authentication authentication) {
        return ResponseEntity.ok(languageService.getAllLanguages(isAdmin(authentication)));
    }

    @PutMapping("/{languageId}")
    public ResponseEntity<LanguageResponse> updateLanguage(
            @PathVariable Long languageId,
            @Valid @RequestBody UpdateLanguageRequest request) {
        return ResponseEntity.ok(languageService.updateLanguage(languageId, request));
    }

    @PostMapping("/{languageId}/deactivate")
    public ResponseEntity<Void> deactivateLanguage(@PathVariable Long languageId) {
        languageService.deactivateLanguage(languageId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{languageId}/reactivate")
    public ResponseEntity<LanguageResponse> reactivateLanguage(@PathVariable Long languageId) {
        return ResponseEntity.ok(languageService.reactivateLanguage(languageId));
    }

    @DeleteMapping("/{languageId}")
    public ResponseEntity<Void> deleteLanguage(@PathVariable Long languageId) {
        languageService.deleteLanguage(languageId);
        return ResponseEntity.noContent().build();
    }

    private boolean isAdmin(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }
}
