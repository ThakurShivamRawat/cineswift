package com.cineswift.user.api.service;

import com.cineswift.user.api.dto.AdminResetPasswordRequest;
import com.cineswift.user.api.dto.AdminUpdateUserRequest;
import com.cineswift.user.api.dto.CreateUserRequest;
import com.cineswift.user.api.dto.UpdatePhoneNumberRequest;
import com.cineswift.user.api.dto.UserResponse;
import com.cineswift.user.api.dto.UserSecurityProfile;

import java.util.List;

public interface UserService {

    UserResponse registerCustomer(CreateUserRequest request);

    UserResponse registerHost(CreateUserRequest request);

    boolean existsActiveHostById(Long userId);

    UserResponse lockAndValidateActiveHost(Long userId);

    UserResponse lockUserForShare(Long userId);

    List<UserResponse> lockUsersForOwnershipTransfer(List<Long> userIdsInAscendingOrder);

    UserResponse getCurrentUserProfile(Long authenticatedUserId);

    UserResponse updateCurrentUserProfile(Long authenticatedUserId, com.cineswift.user.api.dto.UpdateUserProfileRequest request);

    UserResponse addPhoneNumber(Long authenticatedUserId, UpdatePhoneNumberRequest request);

    UserResponse selfDisableAccount(Long authenticatedUserId);

    UserResponse getUserById(Long userId);

    List<UserResponse> listAllUsers();

    com.cineswift.common.dto.PageResponse<UserResponse> searchUsersPaged(
            String search,
            com.cineswift.user.api.model.UserRole role,
            com.cineswift.user.api.model.UserAccountStatus status,
            int page,
            int size,
            String sortBy,
            String sortDir);

    UserResponse adminUpdateUser(Long targetUserId, AdminUpdateUserRequest request, Long authenticatedAdminId);

    UserResponse adminResetPassword(Long targetUserId, AdminResetPasswordRequest request, Long authenticatedAdminId);

    void changePassword(Long authenticatedUserId, String currentPassword, String newPassword);

    UserResponse adminDeleteUser(Long targetUserId, Long authenticatedAdminId);

    UserResponse adminSuspendUser(Long targetUserId, Long authenticatedAdminId);

    UserResponse adminReactivateUser(Long targetUserId, Long authenticatedAdminId);

    UserSecurityProfile getUserSecurityProfile(Long userId);
}
