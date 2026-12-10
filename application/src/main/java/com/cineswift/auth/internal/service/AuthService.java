package com.cineswift.auth.internal.service;

import com.cineswift.auth.api.dto.ChangePasswordRequest;
import com.cineswift.auth.api.dto.LoginRequest;
import com.cineswift.auth.api.dto.LoginResponse;
import com.cineswift.auth.api.exception.InvalidCredentialsException;
import com.cineswift.auth.internal.security.JwtService;
import com.cineswift.user.api.auth.AuthenticatedUser;
import com.cineswift.user.api.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final UserService userService;

    public LoginResponse login(LoginRequest request) {
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(
                            request.email(),
                            request.password()
                    )
            );
        } catch (AuthenticationException ex) {
            log.warn("Authentication failed for user: {}", ex.getMessage());
            throw new InvalidCredentialsException();
        }

        AuthenticatedUser user = (AuthenticatedUser) authentication.getPrincipal();
        String token = jwtService.generateToken(user);
        return LoginResponse.bearer(token, jwtService.getExpirationSeconds());
    }

    public void changePassword(Long userId, ChangePasswordRequest request) {
        userService.changePassword(userId, request.getCurrentPassword(), request.getNewPassword());
    }
}
