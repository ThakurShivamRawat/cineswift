package com.cineswift.user.internal.service;

import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.internal.model.User;
import com.cineswift.user.internal.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserDetailsServiceImpl implements UserDetailsService {

    private final UserRepository userRepository;

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        if (username == null || username.isBlank()) {
            throw new UsernameNotFoundException("Username/email cannot be empty");
        }

        String normalizedEmail = username.trim().toLowerCase(Locale.ROOT);
        User user = userRepository.findByUserEmailAndUserAccountStatus(normalizedEmail, UserAccountStatus.ACTIVE)
                .orElseThrow(() -> new UsernameNotFoundException("No active account found with email: " + normalizedEmail));

        return new UserPrincipal(
                user.getUserId(),
                user.getUserEmail(),
                user.getPasswordHash(),
                user.getUserRole(),
                user.getUserAccountStatus(),
                user.getAuthVersion()
        );
    }
}

