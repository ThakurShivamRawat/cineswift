package com.cineswift.user;

import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
import com.cineswift.user.internal.model.User;
import com.cineswift.user.internal.repository.UserRepository;
import com.cineswift.user.internal.service.UserDetailsServiceImpl;
import com.cineswift.user.internal.service.UserPrincipal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserDetailsServiceTest {

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private UserDetailsServiceImpl userDetailsService;

    @Test
    @DisplayName("loadUserByUsername with valid active user returns UserPrincipal")
    void loadUserByUsernameSuccess() {
        User user = User.builder()
                .userId(1L)
                .userFullName("Active User")
                .userDob(LocalDate.of(1995, 5, 20))
                .userEmail("active@example.com")
                .passwordHash("hashed-pass")
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build();

        when(userRepository.findByUserEmailAndUserAccountStatus("active@example.com", UserAccountStatus.ACTIVE))
                .thenReturn(Optional.of(user));

        UserDetails userDetails = userDetailsService.loadUserByUsername("active@example.com");

        assertThat(userDetails).isInstanceOf(UserPrincipal.class);
        UserPrincipal principal = (UserPrincipal) userDetails;
        assertThat(principal.getUserId()).isEqualTo(1L);
        assertThat(principal.getUserEmail()).isEqualTo("active@example.com");
        assertThat(principal.getPassword()).isEqualTo("hashed-pass");
        assertThat(principal.getUserRole()).isEqualTo(UserRole.CUSTOMER);
        assertThat(principal.isEnabled()).isTrue();
        assertThat(principal.isAccountNonLocked()).isTrue();
    }

    @Test
    @DisplayName("loadUserByUsername with non-existent user throws UsernameNotFoundException")
    void loadUserByUsernameNotFound() {
        when(userRepository.findByUserEmailAndUserAccountStatus("unknown@example.com", UserAccountStatus.ACTIVE))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> userDetailsService.loadUserByUsername("unknown@example.com"))
                .isInstanceOf(UsernameNotFoundException.class)
                .hasMessageContaining("unknown@example.com");
    }

    @Test
    @DisplayName("loadUserByUsername with inactive (suspended/disabled) user throws UsernameNotFoundException")
    void loadUserByUsernameInactiveThrows() {
        when(userRepository.findByUserEmailAndUserAccountStatus("suspended@example.com", UserAccountStatus.ACTIVE))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> userDetailsService.loadUserByUsername("suspended@example.com"))
                .isInstanceOf(UsernameNotFoundException.class)
                .hasMessageContaining("suspended@example.com");
    }
}
