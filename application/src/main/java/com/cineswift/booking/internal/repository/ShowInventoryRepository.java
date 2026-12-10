package com.cineswift.booking.internal.repository;

import com.cineswift.booking.api.model.ShowInventoryStatus;
import com.cineswift.booking.internal.entity.ShowInventory;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface ShowInventoryRepository extends JpaRepository<ShowInventory, Long> {

    List<ShowInventory> findByShowIdOrderBySeatIdAsc(Long showId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT si FROM ShowInventory si WHERE si.showId = :showId ORDER BY si.seatId ASC")
    List<ShowInventory> findByShowIdOrderBySeatIdAscForUpdate(@Param("showId") Long showId);

    Optional<ShowInventory> findByShowIdAndSeatId(Long showId, Long seatId);

    List<ShowInventory> findByShowIdAndHoldId(Long showId, String holdId);

    List<ShowInventory> findByHoldId(String holdId);

    List<ShowInventory> findByShowIdAndSeatIdIn(Long showId, Collection<Long> seatIds);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT si FROM ShowInventory si WHERE si.showId = :showId AND si.seatId IN :seatIds ORDER BY si.seatId ASC")
    List<ShowInventory> findByShowIdAndSeatIdInForUpdate(
            @Param("showId") Long showId,
            @Param("seatIds") Collection<Long> seatIds);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT si FROM ShowInventory si WHERE si.showId = :showId AND si.holdId = :holdId ORDER BY si.seatId ASC")
    List<ShowInventory> findByShowIdAndHoldIdForUpdate(
            @Param("showId") Long showId,
            @Param("holdId") String holdId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT si FROM ShowInventory si WHERE si.holdId = :holdId ORDER BY si.seatId ASC")
    List<ShowInventory> findByHoldIdForUpdate(@Param("holdId") String holdId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT si FROM ShowInventory si WHERE si.holdId IN :holdIds ORDER BY si.seatId ASC")
    List<ShowInventory> findByHoldIdInForUpdate(@Param("holdIds") Collection<String> holdIds);

    @Query("SELECT DISTINCT si.holdId FROM ShowInventory si WHERE si.showId = :showId AND si.seatId IN :seatIds AND si.status = com.cineswift.booking.api.model.ShowInventoryStatus.HELD AND si.holdId IS NOT NULL")
    List<String> findHoldIdsByShowIdAndSeatIdIn(
            @Param("showId") Long showId,
            @Param("seatIds") Collection<Long> seatIds);

    @Query("SELECT si.seatId FROM ShowInventory si WHERE si.showId = :showId AND si.holdId IN :holdIds")
    List<Long> findSeatIdsByShowIdAndHoldIdIn(
            @Param("showId") Long showId,
            @Param("holdIds") Collection<String> holdIds);

    @Query("SELECT (COUNT(si) > 0) FROM ShowInventory si WHERE si.showId = :showId AND si.status = com.cineswift.booking.api.model.ShowInventoryStatus.HELD AND si.holdExpiresAt > :now")
    boolean existsActiveHoldsForShow(@Param("showId") Long showId, @Param("now") Instant now);

    @Query(value = """
            SELECT CASE WHEN COUNT(si.show_inventory_id) > 0 THEN TRUE ELSE FALSE END
            FROM show_inventory si
            JOIN seats st ON si.seat_id = st.seat_id
            WHERE si.show_id = :showId
              AND st.section_id = :sectionId
              AND si.status = 'HELD'
              AND si.hold_expires_at > :now
            """, nativeQuery = true)
    boolean existsActiveHoldsForShowAndSection(
            @Param("showId") Long showId,
            @Param("sectionId") Long sectionId,
            @Param("now") Instant now);

    @Query(value = """
            SELECT CASE WHEN COUNT(si.show_inventory_id) > 0 THEN TRUE ELSE FALSE END
            FROM show_inventory si
            JOIN shows s ON si.show_id = s.show_id
            WHERE s.auditorium_id IN :auditoriumIds
              AND s.show_status = 'SCHEDULED'
              AND si.status = 'HELD'
              AND si.hold_expires_at > :now
            """, nativeQuery = true)
    boolean existsActiveHoldsForAuditoriums(
            @Param("auditoriumIds") Collection<Long> auditoriumIds,
            @Param("now") Instant now);

    @Query(value = """
            SELECT CASE WHEN COUNT(si.show_inventory_id) > 0 THEN TRUE ELSE FALSE END
            FROM show_inventory si
            JOIN shows s ON si.show_id = s.show_id
            WHERE si.seat_id IN :seatIds
              AND s.show_status = 'SCHEDULED'
              AND si.status = 'HELD'
              AND si.hold_expires_at > :now
            """, nativeQuery = true)
    boolean existsActiveHoldsForSeats(
            @Param("seatIds") Collection<Long> seatIds,
            @Param("now") Instant now);

    @Query("SELECT COUNT(DISTINCT si.holdId) FROM ShowInventory si WHERE si.showId = :showId AND si.status = com.cineswift.booking.api.model.ShowInventoryStatus.HELD AND si.holdExpiresAt > :now AND si.holdId IS NOT NULL")
    long countActiveHoldsForShow(@Param("showId") Long showId, @Param("now") Instant now);

    @Query("SELECT DISTINCT si.holdId FROM ShowInventory si WHERE si.status = com.cineswift.booking.api.model.ShowInventoryStatus.HELD AND si.holdExpiresAt <= :now AND si.holdId IS NOT NULL")
    List<String> findDistinctExpiredHoldIds(@Param("now") Instant now);

    @Query("SELECT DISTINCT si.holdId FROM ShowInventory si WHERE si.status = com.cineswift.booking.api.model.ShowInventoryStatus.HELD AND si.holdExpiresAt <= :now AND si.holdId IS NOT NULL")
    List<String> findDistinctExpiredHoldIds(@Param("now") Instant now, org.springframework.data.domain.Pageable pageable);

    @Query("SELECT DISTINCT si.holdId FROM ShowInventory si WHERE si.status = com.cineswift.booking.api.model.ShowInventoryStatus.HELD AND si.holdExpiresAt <= :now AND si.holdId IS NOT NULL AND si.holdId NOT IN :excludedHoldIds")
    List<String> findDistinctExpiredHoldIdsExcluding(
            @Param("now") Instant now,
            @Param("excludedHoldIds") Collection<String> excludedHoldIds,
            org.springframework.data.domain.Pageable pageable);

    @Query("SELECT DISTINCT si.holdId FROM ShowInventory si WHERE si.showId = :showId AND si.status = com.cineswift.booking.api.model.ShowInventoryStatus.HELD AND si.holdExpiresAt <= :now AND si.holdId IS NOT NULL")
    List<String> findDistinctExpiredHoldIdsForShow(@Param("showId") Long showId, @Param("now") Instant now);

    long countByShowId(Long showId);

    boolean existsByShowIdAndStatus(Long showId, ShowInventoryStatus status);

    List<ShowInventory> findByShowIdAndStatus(Long showId, ShowInventoryStatus status);

    void deleteByShowId(Long showId);
}
