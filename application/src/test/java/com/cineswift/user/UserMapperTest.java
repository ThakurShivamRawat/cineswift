package com.cineswift.user;

import com.cineswift.user.api.dto.UserResponse;
import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
import com.cineswift.user.internal.mapper.UserMapper;
import com.cineswift.user.internal.model.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class UserMapperTest {

    private final UserMapper userMapper = Mappers.getMapper(UserMapper.class);

    @Test
    @DisplayName("UserMapper correctly maps User entity to UserResponse DTO")
    void mapsUserToResponse() {
        Instant now = Instant.now();
        LocalDate dob = LocalDate.of(1995, 5, 20);

        User user = User.builder()
                .userId(100L)
                .userFullName("Jane Doe")
                .userEmail("jane@example.com")
                .userPhoneNumber("+1234567890")
                .userDob(dob)
                .userRole(UserRole.HOST)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .createdAt(now)
                .updatedAt(now)
                .build();

        UserResponse response = userMapper.toResponse(user);

        assertThat(response).isNotNull();
        assertThat(response.getUserId()).isEqualTo(100L);
        assertThat(response.getFullName()).isEqualTo("Jane Doe");
        assertThat(response.getEmail()).isEqualTo("jane@example.com");
        assertThat(response.getPhoneNumber()).isEqualTo("+1234567890");
        assertThat(response.getDob()).isEqualTo(dob);
        assertThat(response.getRole()).isEqualTo(UserRole.HOST);
        assertThat(response.getAccountStatus()).isEqualTo(UserAccountStatus.ACTIVE);
        assertThat(response.getCreatedAt()).isEqualTo(now);
        assertThat(response.getUpdatedAt()).isEqualTo(now);
    }
}
