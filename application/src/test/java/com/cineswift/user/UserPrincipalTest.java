package com.cineswift.user;

import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
import com.cineswift.user.internal.service.UserPrincipal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class UserPrincipalTest {

    @Test
    @DisplayName("UserPrincipal exposes fields and authorities correctly")
    void userPrincipalBasicProperties() {
        UserPrincipal principal = new UserPrincipal(
                10L,
                "customer@example.com",
                "hashedPass",
                UserRole.CUSTOMER,
                UserAccountStatus.ACTIVE
        );

        assertThat(principal.getUserId()).isEqualTo(10L);
        assertThat(principal.getUserEmail()).isEqualTo("customer@example.com");
        assertThat(principal.getUsername()).isEqualTo("customer@example.com");
        assertThat(principal.getPassword()).isEqualTo("hashedPass");
        assertThat(principal.getUserRole()).isEqualTo(UserRole.CUSTOMER);
        assertThat(principal.userAccountStatus()).isEqualTo(UserAccountStatus.ACTIVE);
        assertThat(principal.isAccountNonExpired()).isTrue();
        assertThat(principal.isCredentialsNonExpired()).isTrue();
        assertThat(principal.isEnabled()).isTrue();
        assertThat(principal.isAccountNonLocked()).isTrue();
        assertThat(principal.getAuthorities()).extracting("authority").containsExactly("ROLE_CUSTOMER");
    }

    @Test
    @DisplayName("UserPrincipal status affects isEnabled and isAccountNonLocked")
    void userPrincipalAccountStatusFlags() {
        UserPrincipal disabledPrincipal = new UserPrincipal(
                11L,
                "disabled@example.com",
                "hashedPass",
                UserRole.HOST,
                UserAccountStatus.DISABLED
        );
        assertThat(disabledPrincipal.isEnabled()).isFalse();
        assertThat(disabledPrincipal.isAccountNonLocked()).isTrue();
        assertThat(disabledPrincipal.getAuthorities()).extracting("authority").containsExactly("ROLE_HOST");

        UserPrincipal suspendedPrincipal = new UserPrincipal(
                12L,
                "suspended@example.com",
                "hashedPass",
                UserRole.ADMIN,
                UserAccountStatus.SUSPENDED
        );
        assertThat(suspendedPrincipal.isEnabled()).isFalse();
        assertThat(suspendedPrincipal.isAccountNonLocked()).isFalse();
        assertThat(suspendedPrincipal.getAuthorities()).extracting("authority").containsExactly("ROLE_ADMIN");
    }
}

