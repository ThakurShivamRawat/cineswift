package com.cineswift.movie.api;

import com.cineswift.movie.api.dto.CertificateResponse;
import com.cineswift.movie.api.dto.CreateCertificateRequest;
import com.cineswift.movie.api.dto.UpdateCertificateRequest;
import com.cineswift.movie.api.service.CertificateService;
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
@RequestMapping("/api/certificates")
@RequiredArgsConstructor
public class CertificateController {

    private final CertificateService certificateService;

    @PostMapping
    public ResponseEntity<CertificateResponse> createCertificate(@Valid @RequestBody CreateCertificateRequest request) {
        CertificateResponse response = certificateService.createCertificate(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{certificateId}")
    public ResponseEntity<CertificateResponse> getCertificateById(
            @PathVariable Long certificateId,
            Authentication authentication) {
        return ResponseEntity.ok(certificateService.getCertificateById(certificateId, isAdmin(authentication)));
    }

    @GetMapping
    public ResponseEntity<List<CertificateResponse>> getAllCertificates(Authentication authentication) {
        return ResponseEntity.ok(certificateService.getAllCertificates(isAdmin(authentication)));
    }

    @PutMapping("/{certificateId}")
    public ResponseEntity<CertificateResponse> updateCertificate(
            @PathVariable Long certificateId,
            @Valid @RequestBody UpdateCertificateRequest request) {
        return ResponseEntity.ok(certificateService.updateCertificate(certificateId, request));
    }

    @PostMapping("/{certificateId}/deactivate")
    public ResponseEntity<Void> deactivateCertificate(@PathVariable Long certificateId) {
        certificateService.deactivateCertificate(certificateId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{certificateId}/reactivate")
    public ResponseEntity<CertificateResponse> reactivateCertificate(@PathVariable Long certificateId) {
        return ResponseEntity.ok(certificateService.reactivateCertificate(certificateId));
    }

    @DeleteMapping("/{certificateId}")
    public ResponseEntity<Void> deleteCertificate(@PathVariable Long certificateId) {
        certificateService.deleteCertificate(certificateId);
        return ResponseEntity.noContent().build();
    }

    private boolean isAdmin(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }
}
