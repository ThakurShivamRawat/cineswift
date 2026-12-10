package com.cineswift.user.api;

import com.cineswift.user.api.dto.AdminResetPasswordRequest;
import com.cineswift.user.api.dto.AdminUpdateUserRequest;
import com.cineswift.user.api.dto.CreateUserRequest;
import com.cineswift.user.api.dto.UpdatePhoneNumberRequest;
import com.cineswift.user.api.dto.UserResponse;
import com.cineswift.user.api.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @PostMapping("/register/customer")
    public ResponseEntity<UserResponse> registerCustomer(@Valid @RequestBody CreateUserRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(userService.registerCustomer(request));
    }

    @PostMapping("/register/host")
    public ResponseEntity<UserResponse> registerHost(@Valid @RequestBody CreateUserRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(userService.registerHost(request));
    }

    @GetMapping("/me")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'HOST', 'ADMIN')")
    public ResponseEntity<UserResponse> getCurrentUser(@AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        return ResponseEntity.ok(userService.getCurrentUserProfile(userId));
    }

    @PatchMapping("/me")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'HOST', 'ADMIN')")
    public ResponseEntity<UserResponse> updateCurrentUserProfile(
            @Valid @RequestBody com.cineswift.user.api.dto.UpdateUserProfileRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        return ResponseEntity.ok(userService.updateCurrentUserProfile(userId, request));
    }

    @PatchMapping("/me/phone-number")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'HOST', 'ADMIN')")
    public ResponseEntity<UserResponse> addPhoneNumber(
            @Valid @RequestBody UpdatePhoneNumberRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        return ResponseEntity.ok(userService.addPhoneNumber(userId, request));
    }

    @DeleteMapping("/me")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'HOST')")
    public ResponseEntity<UserResponse> selfDisableAccount(@AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        return ResponseEntity.ok(userService.selfDisableAccount(userId));
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> listAllUsers(
            @org.springframework.web.bind.annotation.RequestParam(required = false) String search,
            @org.springframework.web.bind.annotation.RequestParam(required = false) com.cineswift.user.api.model.UserRole role,
            @org.springframework.web.bind.annotation.RequestParam(required = false) com.cineswift.user.api.model.UserAccountStatus status,
            @org.springframework.web.bind.annotation.RequestParam(required = false) Integer page,
            @org.springframework.web.bind.annotation.RequestParam(required = false) Integer size,
            @org.springframework.web.bind.annotation.RequestParam(defaultValue = "userId") String sortBy,
            @org.springframework.web.bind.annotation.RequestParam(defaultValue = "asc") String sortDir) {
        if (page != null || size != null || search != null || role != null || status != null) {
            int p = page != null ? page : 0;
            int s = size != null ? size : 20;
            return ResponseEntity.ok(userService.searchUsersPaged(search, role, status, p, s, sortBy, sortDir));
        }
        return ResponseEntity.ok(userService.listAllUsers());
    }

    @GetMapping("/{userId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<UserResponse> getUserById(@PathVariable Long userId) {
        return ResponseEntity.ok(userService.getUserById(userId));
    }

    @PutMapping("/{userId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<UserResponse> adminUpdateUser(
            @PathVariable Long userId,
            @Valid @RequestBody AdminUpdateUserRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        Long adminId = Long.valueOf(jwt.getSubject());
        return ResponseEntity.ok(userService.adminUpdateUser(userId, request, adminId));
    }

    @PostMapping("/{userId}/reset-password")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<UserResponse> adminResetPassword(
            @PathVariable Long userId,
            @Valid @RequestBody AdminResetPasswordRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        Long adminId = Long.valueOf(jwt.getSubject());
        return ResponseEntity.ok(userService.adminResetPassword(userId, request, adminId));
    }

    @DeleteMapping("/{userId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<UserResponse> adminDeleteUser(
            @PathVariable Long userId,
            @AuthenticationPrincipal Jwt jwt) {
        Long adminId = Long.valueOf(jwt.getSubject());
        return ResponseEntity.ok(userService.adminDeleteUser(userId, adminId));
    }

    @PutMapping("/{userId}/suspend")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<UserResponse> adminSuspendUser(
            @PathVariable Long userId,
            @AuthenticationPrincipal Jwt jwt) {
        Long adminId = Long.valueOf(jwt.getSubject());
        return ResponseEntity.ok(userService.adminSuspendUser(userId, adminId));
    }

    @PutMapping("/{userId}/reactivate")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<UserResponse> adminReactivateUser(
            @PathVariable Long userId,
            @AuthenticationPrincipal Jwt jwt) {
        Long adminId = Long.valueOf(jwt.getSubject());
        return ResponseEntity.ok(userService.adminReactivateUser(userId, adminId));
    }
}
