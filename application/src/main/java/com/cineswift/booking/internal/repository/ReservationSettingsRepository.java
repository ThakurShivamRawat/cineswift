package com.cineswift.booking.internal.repository;

import com.cineswift.booking.internal.entity.ReservationSettings;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface ReservationSettingsRepository extends JpaRepository<ReservationSettings, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM ReservationSettings s WHERE s.id = :id")
    Optional<ReservationSettings> findByIdForUpdate(@Param("id") Long id);
}
