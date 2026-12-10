package com.cineswift.user.internal.service;

import com.cineswift.auth.api.exception.InvalidCredentialsException;
import com.cineswift.common.dto.PageResponse;
import com.cineswift.common.exception.ConflictException;
import com.cineswift.common.exception.ResourceNotFoundException;
import com.cineswift.user.api.dto.AdminResetPasswordRequest;
import com.cineswift.user.api.dto.AdminUpdateUserRequest;
import com.cineswift.user.api.dto.CreateUserRequest;
import com.cineswift.user.api.dto.UpdatePhoneNumberRequest;
import com.cineswift.user.api.dto.UserResponse;
import com.cineswift.user.api.dto.UserSecurityProfile;
import com.cineswift.user.api.event.HostAccountDeactivatedEvent;
import com.cineswift.user.api.exception.DuplicateEmailException;
import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
import com.cineswift.user.api.service.UserService;
import com.cineswift.user.internal.mapper.UserMapper;
import com.cineswift.user.internal.model.User;
import com.cineswift.user.internal.repository.UserRepository;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Slf4j
public class UserServiceImpl implements UserService {

    private final UserRepository userRepository;
    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher eventPublisher;

    @Override
    @Transactional
    public UserResponse registerCustomer(CreateUserRequest request) {
        return registerUser(request, UserRole.CUSTOMER);
    }

    @Override
    @Transactional
    public UserResponse registerHost(CreateUserRequest request) {
        return registerUser(request, UserRole.HOST);
    }

    private UserResponse registerUser(CreateUserRequest request, UserRole role) {
        String normalizedEmail = request.getEmail().trim().toLowerCase(Locale.ROOT);

        if (userRepository.existsByUserEmailAndUserAccountStatus(normalizedEmail, UserAccountStatus.ACTIVE)) {
            throw new DuplicateEmailException("An account with this email already exists");
        }

        User user = User.builder()
                .userFullName(request.getFullName())
                .userDob(request.getDob())
                .userEmail(normalizedEmail)
                .passwordHash(passwordEncoder.encode(request.getPassword()))
                .userPhoneNumber(request.getPhoneNumber())
                .userRole(role)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build();

        try {
            User savedUser = userRepository.saveAndFlush(user);
            log.info("Registered user with id: {}, role: {}", savedUser.getUserId(), role);
            return userMapper.toResponse(savedUser);
        } catch (DataIntegrityViolationException ex) {
            if (isDuplicateEmailViolation(ex)) {
                log.warn("Database unique constraint violation on active email: {}", normalizedEmail);
                throw new DuplicateEmailException("An account with this email already exists");
            }
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public UserResponse getCurrentUserProfile(Long authenticatedUserId) {
        User user = userRepository.findById(authenticatedUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + authenticatedUserId));
        if (user.getUserAccountStatus() != UserAccountStatus.ACTIVE) {
            throw new ConflictException("Account is not active");
        }
        return userMapper.toResponse(user);
    }

    @Override
    @Transactional
    public UserResponse updateCurrentUserProfile(Long authenticatedUserId, com.cineswift.user.api.dto.UpdateUserProfileRequest request) {
        User user = userRepository.findById(authenticatedUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + authenticatedUserId));

        if (user.getUserAccountStatus() != UserAccountStatus.ACTIVE) {
            throw new ConflictException("Cannot update profile: account is " + user.getUserAccountStatus());
        }

        if (request.getFullName() != null && !request.getFullName().trim().isEmpty()) {
            user.setUserFullName(request.getFullName().trim());
        }
        if (request.getDob() != null) {
            user.setUserDob(request.getDob());
        }
        if (request.getPhoneNumber() != null && !request.getPhoneNumber().trim().isEmpty()) {
            user.setUserPhoneNumber(request.getPhoneNumber().trim());
        }
        user.setUpdatedAt(Instant.now());
        User saved = userRepository.save(user);
        log.info("Updated profile for user id: {}", authenticatedUserId);
        return userMapper.toResponse(saved);
    }

    @Override
    @Transactional
    public UserResponse addPhoneNumber(Long authenticatedUserId, UpdatePhoneNumberRequest request) {
        Instant now = Instant.now();
        int updated = userRepository.updatePhoneNumberIfEmpty(
                authenticatedUserId, request.getPhoneNumber(), now, UserAccountStatus.ACTIVE);

        if (updated == 1) {
            User user = userRepository.findById(authenticatedUserId)
                    .orElseThrow(() -> new ResourceNotFoundException("User not found"));
            log.info("Updated phone number for user id: {}", authenticatedUserId);
            return userMapper.toResponse(user);
        }

        User user = userRepository.findById(authenticatedUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + authenticatedUserId));

        if (user.getUserAccountStatus() != UserAccountStatus.ACTIVE) {
            throw new ConflictException("Cannot add phone number: account is " + user.getUserAccountStatus());
        }

        if (user.getUserPhoneNumber() != null && !user.getUserPhoneNumber().isBlank()) {
            throw new ConflictException("Phone number has already been recorded and cannot be modified");
        }

        throw new ConflictException("Failed to update phone number");
    }

    @Override
    @Transactional
    public UserResponse selfDisableAccount(Long authenticatedUserId) {
        User user = userRepository.findById(authenticatedUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + authenticatedUserId));

        if (user.getUserRole() == UserRole.ADMIN) {
            throw new ConflictException("Cannot disable an administrator account through self-service");
        }

        if (user.getUserAccountStatus() == UserAccountStatus.DISABLED) {
            return userMapper.toResponse(user);
        }

        user.setUserAccountStatus(UserAccountStatus.DISABLED);
        incrementAuthVersion(user);
        user.setUpdatedAt(Instant.now());
        User saved = userRepository.saveAndFlush(user);
        if (saved.getUserRole() == UserRole.HOST) {
            eventPublisher.publishEvent(new HostAccountDeactivatedEvent(saved.getUserId()));
        }
        log.info("User {} self-disabled their account. Auth version incremented to {}",
                authenticatedUserId, saved.getAuthVersion());
        return userMapper.toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public UserResponse getUserById(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));
        return userMapper.toResponse(user);
    }

    @Override
    @Transactional(readOnly = true)
    public List<UserResponse> listAllUsers() {
        return userRepository.findAllByOrderByUserIdAsc().stream()
                .map(userMapper::toResponse)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<UserResponse> searchUsersPaged(
            String search,
            UserRole role,
            UserAccountStatus status,
            int page,
            int size,
            String sortBy,
            String sortDir) {
        if (page < 0) {
            throw new IllegalArgumentException("Page index must not be negative");
        }
        if (size < 1 || size > 100) {
            throw new IllegalArgumentException("Page size must be between 1 and 100");
        }

        String entityProp = switch (sortBy != null ? sortBy.trim().toLowerCase() : "") {
            case "fullname", "userfullname" -> "userFullName";
            case "email", "useremail" -> "userEmail";
            case "createdat" -> "createdAt";
            default -> "userId";
        };

        Sort.Direction direction = "DESC".equalsIgnoreCase(sortDir) ? Sort.Direction.DESC : Sort.Direction.ASC;
        Sort sort = Sort.by(direction, entityProp);
        if (!"userId".equals(entityProp)) {
            sort = sort.and(Sort.by(Sort.Direction.ASC, "userId"));
        }
        PageRequest pageRequest = PageRequest.of(page, size, sort);

        Specification<User> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (role != null) {
                predicates.add(cb.equal(root.get("userRole"), role));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("userAccountStatus"), status));
            }
            if (search != null && !search.trim().isEmpty()) {
                String term = "%" + search.trim().toLowerCase() + "%";
                Predicate nameLike = cb.like(cb.lower(root.get("userFullName")), term);
                Predicate emailLike = cb.like(cb.lower(root.get("userEmail")), term);
                predicates.add(cb.or(nameLike, emailLike));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<User> userPage = userRepository.findAll(spec, pageRequest);
        List<UserResponse> content = userPage.getContent().stream()
                .map(userMapper::toResponse)
                .toList();

        return PageResponse.<UserResponse>builder()
                .content(content)
                .page(userPage.getNumber())
                .size(userPage.getSize())
                .totalElements(userPage.getTotalElements())
                .totalPages(userPage.getTotalPages())
                .build();
    }

    @Override
    @Transactional
    public UserResponse adminUpdateUser(Long targetUserId, AdminUpdateUserRequest request, Long authenticatedAdminId) {
        verifyCallerIsAdmin(authenticatedAdminId);

        User target = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + targetUserId));

        if (target.getUserRole() == UserRole.ADMIN) {
            throw new ConflictException("Cannot modify an administrator account");
        }

        String normalizedEmail = request.getEmail().trim().toLowerCase(Locale.ROOT);
        if (!normalizedEmail.equalsIgnoreCase(target.getUserEmail())
                && target.getUserAccountStatus() == UserAccountStatus.ACTIVE
                && userRepository.existsByUserEmailAndUserAccountStatusAndUserIdNot(
                normalizedEmail, UserAccountStatus.ACTIVE, targetUserId)) {
            throw new DuplicateEmailException("An active account with this email already exists");
        }

        target.setUserFullName(request.getFullName());
        target.setUserDob(request.getDob());
        target.setUserEmail(normalizedEmail);
        target.setUserPhoneNumber(request.getPhoneNumber());
        target.setUpdatedAt(Instant.now());

        try {
            User saved = userRepository.saveAndFlush(target);
            log.info("Admin {} updated user {}", authenticatedAdminId, targetUserId);
            return userMapper.toResponse(saved);
        } catch (DataIntegrityViolationException ex) {
            if (isDuplicateEmailViolation(ex)) {
                throw new DuplicateEmailException("An active account with this email already exists");
            }
            throw ex;
        }
    }

    @Override
    @Transactional
    public UserResponse adminResetPassword(Long targetUserId, AdminResetPasswordRequest request, Long authenticatedAdminId) {
        verifyCallerIsAdmin(authenticatedAdminId);

        User target = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + targetUserId));

        if (target.getUserRole() == UserRole.ADMIN && !targetUserId.equals(authenticatedAdminId)) {
            throw new ConflictException("Cannot reset password for another administrator");
        }

        target.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
        incrementAuthVersion(target);
        target.setUpdatedAt(Instant.now());
        User saved = userRepository.saveAndFlush(target);
        log.info("Admin {} securely reset password for user id {}. Auth version incremented to {}",
                authenticatedAdminId, targetUserId, target.getAuthVersion());
        return userMapper.toResponse(saved);
    }

    @Override
    @Transactional
    public void changePassword(Long authenticatedUserId, String currentPassword, String newPassword) {
        if (authenticatedUserId == null) {
            throw new InvalidCredentialsException("Authentication required");
        }
        User user = userRepository.findById(authenticatedUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + authenticatedUserId));

        if (user.getUserAccountStatus() != UserAccountStatus.ACTIVE) {
            throw new ConflictException("Cannot change password: account is " + user.getUserAccountStatus());
        }

        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new InvalidCredentialsException("Current password is incorrect");
        }

        if (newPassword == null || newPassword.isBlank()) {
            throw new IllegalArgumentException("New password is required");
        }
        if (newPassword.length() < 8) {
            throw new IllegalArgumentException("Password must be at least 8 characters");
        }

        user.setPasswordHash(passwordEncoder.encode(newPassword));
        incrementAuthVersion(user);
        user.setUpdatedAt(Instant.now());
        userRepository.saveAndFlush(user);
        log.info("User {} successfully changed their password. Auth version incremented to {}",
                authenticatedUserId, user.getAuthVersion());
    }

    @Override
    @Transactional
    public UserResponse adminDeleteUser(Long targetUserId, Long authenticatedAdminId) {
        verifyCallerIsAdmin(authenticatedAdminId);

        User target = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + targetUserId));

        if (target.getUserRole() == UserRole.ADMIN) {
            throw new ConflictException("Cannot delete or disable an administrator account");
        }

        if (target.getUserAccountStatus() == UserAccountStatus.DISABLED) {
            return userMapper.toResponse(target);
        }

        target.setUserAccountStatus(UserAccountStatus.DISABLED);
        incrementAuthVersion(target);
        target.setUpdatedAt(Instant.now());
        User saved = userRepository.saveAndFlush(target);
        if (saved.getUserRole() == UserRole.HOST) {
            eventPublisher.publishEvent(new HostAccountDeactivatedEvent(saved.getUserId()));
        }
        log.info("Admin {} soft-deleted user {}. Auth version incremented to {}",
                authenticatedAdminId, targetUserId, saved.getAuthVersion());
        return userMapper.toResponse(saved);
    }

    @Override
    @Transactional
    public UserResponse adminSuspendUser(Long targetUserId, Long authenticatedAdminId) {
        verifyCallerIsAdmin(authenticatedAdminId);

        User target = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + targetUserId));

        if (target.getUserRole() == UserRole.ADMIN) {
            throw new ConflictException("Cannot suspend an administrator account");
        }

        if (target.getUserAccountStatus() == UserAccountStatus.SUSPENDED) {
            return userMapper.toResponse(target);
        }

        target.setUserAccountStatus(UserAccountStatus.SUSPENDED);
        incrementAuthVersion(target);
        target.setUpdatedAt(Instant.now());
        User saved = userRepository.saveAndFlush(target);
        if (saved.getUserRole() == UserRole.HOST) {
            eventPublisher.publishEvent(new HostAccountDeactivatedEvent(saved.getUserId()));
        }
        log.info("Admin {} suspended user {}. Auth version incremented to {}",
                authenticatedAdminId, targetUserId, saved.getAuthVersion());
        return userMapper.toResponse(saved);
    }

    @Override
    @Transactional
    public UserResponse adminReactivateUser(Long targetUserId, Long authenticatedAdminId) {
        verifyCallerIsAdmin(authenticatedAdminId);

        User target = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + targetUserId));

        if (target.getUserRole() == UserRole.ADMIN) {
            throw new ConflictException("Cannot reactivate an administrator account via this endpoint");
        }

        if (target.getUserAccountStatus() == UserAccountStatus.ACTIVE) {
            return userMapper.toResponse(target);
        }

        if (userRepository.existsByUserEmailAndUserAccountStatusAndUserIdNot(
                target.getUserEmail(), UserAccountStatus.ACTIVE, targetUserId)) {
            throw new ConflictException("Cannot reactivate account: email " + target.getUserEmail() + " is currently in use by another active account");
        }

        target.setUserAccountStatus(UserAccountStatus.ACTIVE);
        incrementAuthVersion(target);
        target.setUpdatedAt(Instant.now());

        try {
            User saved = userRepository.saveAndFlush(target);
            log.info("Admin {} reactivated user {}. Auth version incremented to {}",
                    authenticatedAdminId, targetUserId, saved.getAuthVersion());
            return userMapper.toResponse(saved);
        } catch (DataIntegrityViolationException ex) {
            if (isDuplicateEmailViolation(ex)) {
                throw new ConflictException("Cannot reactivate account: email is currently in use by another active account");
            }
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public UserSecurityProfile getUserSecurityProfile(Long userId) {
        if (userId == null) {
            return null;
        }
        User user = userRepository.findById(userId).orElse(null);
        if (user == null) {
            return null;
        }
        return new UserSecurityProfile(
                user.getUserId(),
                user.getUserEmail(),
                user.getUserRole(),
                user.getUserAccountStatus(),
                user.getAuthVersion() != null ? user.getAuthVersion() : 0
        );
    }

    @Override
    @Transactional
    public UserResponse lockAndValidateActiveHost(Long userId) {
        if (userId == null) {
            throw new ConflictException("Host user ID must be provided");
        }
        User user = userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Host user not found with id: " + userId));
        if (user.getUserRole() != UserRole.HOST) {
            throw new ConflictException("Specified user is not a host: " + userId);
        }
        if (user.getUserAccountStatus() != UserAccountStatus.ACTIVE) {
            throw new ConflictException("Host account is not active: " + userId + " (status: " + user.getUserAccountStatus() + ")");
        }
        return userMapper.toResponse(user);
    }

    @Override
    @Transactional
    public List<UserResponse> lockUsersForOwnershipTransfer(List<Long> userIdsInAscendingOrder) {
        if (userIdsInAscendingOrder == null || userIdsInAscendingOrder.isEmpty()) {
            return List.of();
        }
        return userIdsInAscendingOrder.stream()
                .map(id -> userRepository.findByIdForUpdate(id)
                        .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + id)))
                .map(userMapper::toResponse)
                .toList();
    }

    @Override
    @Transactional
    public UserResponse lockUserForShare(Long userId) {
        if (userId == null) {
            throw new ConflictException("User ID must be provided");
        }
        User user = userRepository.findByIdForShare(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));
        return userMapper.toResponse(user);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsActiveHostById(Long userId) {
        if (userId == null) {
            return false;
        }
        return userRepository.existsByUserIdAndUserRoleAndUserAccountStatus(
                userId, UserRole.HOST, UserAccountStatus.ACTIVE);
    }

    private void verifyCallerIsAdmin(Long adminUserId) {
        if (adminUserId == null) {
            throw new ConflictException("Authenticated administrator ID is required");
        }
        User admin = userRepository.findById(adminUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Administrator not found with id: " + adminUserId));
        if (admin.getUserRole() != UserRole.ADMIN || admin.getUserAccountStatus() != UserAccountStatus.ACTIVE) {
            throw new ConflictException("Caller is not an active administrator in the database");
        }
    }

    private boolean isDuplicateEmailViolation(DataIntegrityViolationException ex) {
        Throwable cause = ex.getCause();
        while (cause != null) {
            if (cause instanceof ConstraintViolationException cve) {
                String constraintName = cve.getConstraintName();
                if (constraintName != null) {
                    String lower = constraintName.toLowerCase(Locale.ROOT);
                    if (lower.contains("uk_users_active_email") || lower.contains("uk_users_user_email")) {
                        return true;
                    }
                }
            }
            String message = cause.getMessage();
            if (message != null) {
                String lower = message.toLowerCase(Locale.ROOT);
                if (lower.contains("uk_users_active_email") || lower.contains("uk_users_user_email")) {
                    return true;
                }
            }
            cause = cause.getCause();
        }
        return false;
    }

    private void incrementAuthVersion(User user) {
        user.setAuthVersion(user.getAuthVersion() + 1);
    }
}
