package com.cineswift.auth;

import com.cineswift.auth.api.dto.ChangePasswordRequest;
import com.cineswift.auth.api.dto.LoginRequest;
import com.cineswift.auth.api.dto.LoginResponse;
import com.cineswift.auth.api.exception.InvalidCredentialsException;
import com.cineswift.auth.internal.security.JwtService;
import com.cineswift.auth.internal.service.AuthService;
import com.cineswift.user.api.auth.AuthenticatedUser;
import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
import com.cineswift.user.api.service.UserService;
import com.cineswift.user.internal.service.UserPrincipal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private AuthenticationManager authenticationManager;

    @Mock
    private JwtService jwtService;

    @Mock
    private UserService userService;

    @InjectMocks
    private AuthService authService;

    @Test
    @DisplayName("login succeeds with valid credentials and returns Bearer token with expiration")
    void login_successful_returnsLoginResponse() {
        LoginRequest request = new LoginRequest("user@example.com", "Password123!");
        AuthenticatedUser userPrincipal = new UserPrincipal(
                10L, "user@example.com", "hashed_pwd", UserRole.CUSTOMER, UserAccountStatus.ACTIVE, 0
        );

        Authentication authResult = new UsernamePasswordAuthenticationToken(userPrincipal, null, userPrincipal.getAuthorities());
        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenReturn(authResult);
        when(jwtService.generateToken(userPrincipal)).thenReturn("mock.jwt.token");
        when(jwtService.getExpirationSeconds()).thenReturn(86400L);

        LoginResponse response = authService.login(request);

        assertThat(response).isNotNull();
        assertThat(response.accessToken()).isEqualTo("mock.jwt.token");
        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.expiresIn()).isEqualTo(86400L);
    }

    @Test
    @DisplayName("login throws InvalidCredentialsException when authenticationManager fails")
    void login_authenticationFails_throwsInvalidCredentialsException() {
        LoginRequest request = new LoginRequest("user@example.com", "WrongPassword!");

        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenThrow(new BadCredentialsException("Bad credentials"));

        assertThatThrownBy(() -> authService.login(request))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    @DisplayName("changePassword delegates to userService.changePassword")
    void changePassword_delegatesToUserService() {
        ChangePasswordRequest request = new ChangePasswordRequest("OldPass123!", "NewPass456!");

        authService.changePassword(10L, request);

        verify(userService).changePassword(10L, "OldPass123!", "NewPass456!");
    }
}
