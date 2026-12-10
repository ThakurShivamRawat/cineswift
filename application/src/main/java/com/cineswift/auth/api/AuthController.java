package com.cineswift.auth.api;

import com.cineswift.auth.api.dto.ChangePasswordRequest;
import com.cineswift.auth.api.dto.LoginRequest;
import com.cineswift.auth.api.dto.LoginResponse;
import com.cineswift.auth.api.dto.MeResponse;
import com.cineswift.auth.api.exception.InvalidCredentialsException;
import com.cineswift.auth.internal.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(authService.login(request));
    }

    @PutMapping("/password")
    public ResponseEntity<Map<String, String>> changePassword(
            @Valid @RequestBody ChangePasswordRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null) {
            throw new InvalidCredentialsException("Authentication required");
        }
        Long userId = Long.valueOf(jwt.getSubject());
        authService.changePassword(userId, request);
        return ResponseEntity.ok(Map.of("message", "Password changed successfully"));
    }

    @GetMapping("/me")
    public ResponseEntity<MeResponse> me(@AuthenticationPrincipal Jwt jwt) {
        Long userId = jwt.getSubject() != null ? Long.valueOf(jwt.getSubject()) : null;
        String email = jwt.getClaimAsString("email");
        String role = jwt.getClaimAsString("role");

        return ResponseEntity.ok(new MeResponse(userId, email, role));
    }
}

