package com.cineswift.user.internal.repository;

import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
import com.cineswift.user.internal.model.User;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long>, JpaSpecificationExecutor<User> {

    @Query("""
            SELECT u FROM User u
            WHERE LOWER(TRIM(u.userEmail)) = LOWER(TRIM(:userEmail))
            """)
    Optional<User> findByUserEmail(@Param("userEmail") String userEmail);

    @Query("""
            SELECT u FROM User u
            WHERE LOWER(TRIM(u.userEmail)) = LOWER(TRIM(:userEmail))
              AND u.userAccountStatus = :userAccountStatus
            """)
    Optional<User> findByUserEmailAndUserAccountStatus(
            @Param("userEmail") String userEmail,
            @Param("userAccountStatus") UserAccountStatus userAccountStatus
    );

    @Query("""
            SELECT COUNT(u) > 0 FROM User u
            WHERE LOWER(TRIM(u.userEmail)) = LOWER(TRIM(:userEmail))
            """)
    boolean existsByUserEmail(@Param("userEmail") String userEmail);

    @Query("""
            SELECT COUNT(u) > 0 FROM User u
            WHERE LOWER(TRIM(u.userEmail)) = LOWER(TRIM(:userEmail))
              AND u.userAccountStatus = :userAccountStatus
            """)
    boolean existsByUserEmailAndUserAccountStatus(
            @Param("userEmail") String userEmail,
            @Param("userAccountStatus") UserAccountStatus userAccountStatus
    );

    @Query("""
            SELECT COUNT(u) > 0 FROM User u
            WHERE LOWER(TRIM(u.userEmail)) = LOWER(TRIM(:userEmail))
              AND u.userAccountStatus = :userAccountStatus
              AND u.userId != :userId
            """)
    boolean existsByUserEmailAndUserAccountStatusAndUserIdNot(
            @Param("userEmail") String userEmail,
            @Param("userAccountStatus") UserAccountStatus userAccountStatus,
            @Param("userId") Long userId
    );

    boolean existsByUserIdAndUserRoleAndUserAccountStatus(Long userId, UserRole userRole, UserAccountStatus userAccountStatus);

    List<User> findAllByOrderByUserIdAsc();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM User u WHERE u.userId = :userId")
    Optional<User> findByIdForUpdate(@Param("userId") Long userId);

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("SELECT u FROM User u WHERE u.userId = :userId")
    Optional<User> findByIdForShare(@Param("userId") Long userId);

    @Modifying
    @Query("""
            UPDATE User u
            SET u.userPhoneNumber = :phoneNumber, u.updatedAt = :now
            WHERE u.userId = :userId
              AND (u.userPhoneNumber IS NULL OR u.userPhoneNumber = '')
              AND u.userAccountStatus = :status
            """)
    int updatePhoneNumberIfEmpty(
            @Param("userId") Long userId,
            @Param("phoneNumber") String phoneNumber,
            @Param("now") Instant now,
            @Param("status") UserAccountStatus status
    );
}
