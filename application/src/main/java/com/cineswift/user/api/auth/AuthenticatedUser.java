package com.cineswift.user.api.auth;

import com.cineswift.user.api.model.UserRole;
import org.springframework.security.core.userdetails.UserDetails;

public interface AuthenticatedUser extends UserDetails {

    Long getUserId();

    String getUserEmail();

    UserRole getUserRole();

    Integer getAuthVersion();
}

