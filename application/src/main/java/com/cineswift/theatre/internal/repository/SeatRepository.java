package com.cineswift.theatre.internal.repository;

import com.cineswift.theatre.api.model.SeatStatus;
import com.cineswift.theatre.internal.model.Seat;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SeatRepository extends JpaRepository<Seat, Long> {

    List<Seat> findBySectionSectionId(Long sectionId);

    List<Seat> findBySectionSectionIdOrderBySeatIdAsc(Long sectionId);

    List<Seat> findBySectionSectionIdAndSeatStatus(Long sectionId, SeatStatus seatStatus);

    List<Seat> findBySectionSectionIdAndSeatStatusOrderBySeatIdAsc(Long sectionId, SeatStatus seatStatus);

    List<Seat> findBySectionSectionIdAndSeatStatusNotOrderBySeatIdAsc(Long sectionId, SeatStatus seatStatus);

    boolean existsBySectionSectionIdAndRowNameAndSeatPosition(Long sectionId, String rowName, Integer seatPosition);

    boolean existsBySectionSectionIdAndGridRowAndGridCol(Long sectionId, Integer gridRow, Integer gridCol);

    @Query("""
            SELECT CASE WHEN COUNT(s) > 0 THEN TRUE ELSE FALSE END
            FROM Seat s
            WHERE s.auditorium.auditoriumId = :auditoriumId
              AND s.gridRow = :gridRow
              AND s.gridCol = :gridCol
              AND s.seatStatus != com.cineswift.theatre.api.model.SeatStatus.DELETED
              AND (:seatId IS NULL OR s.seatId != :seatId)
            """)
    boolean existsOtherNonDeletedByAuditoriumAndGrid(
            @Param("auditoriumId") Long auditoriumId,
            @Param("gridRow") Integer gridRow,
            @Param("gridCol") Integer gridCol,
            @Param("seatId") Long seatId);

    @Query("""
            SELECT CASE WHEN COUNT(s) > 0 THEN TRUE ELSE FALSE END
            FROM Seat s
            WHERE s.section.sectionId = :sectionId
              AND TRIM(s.rowName) = TRIM(:rowName)
              AND s.seatPosition = :seatPosition
              AND s.seatStatus != com.cineswift.theatre.api.model.SeatStatus.DELETED
              AND (:seatId IS NULL OR s.seatId != :seatId)
            """)
    boolean existsOtherNonDeletedBySectionAndPhysicalPosition(
            @Param("sectionId") Long sectionId,
            @Param("rowName") String rowName,
            @Param("seatPosition") Integer seatPosition,
            @Param("seatId") Long seatId);

    boolean existsBySectionSectionId(Long sectionId);

    boolean existsBySectionAuditoriumAuditoriumIdAndGridRowGreaterThanEqual(Long auditoriumId, Integer gridRow);

    boolean existsBySectionAuditoriumAuditoriumIdAndGridColGreaterThanEqual(Long auditoriumId, Integer gridCol);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Seat s WHERE s.seatId = :seatId")
    Optional<Seat> findByIdForUpdate(@Param("seatId") Long seatId);

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("SELECT s FROM Seat s WHERE s.seatId = :seatId")
    Optional<Seat> findByIdForShare(@Param("seatId") Long seatId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Seat s WHERE s.section.sectionId = :sectionId ORDER BY s.seatId ASC")
    List<Seat> findBySectionSectionIdOrderBySeatIdAscForUpdate(@Param("sectionId") Long sectionId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Seat s WHERE s.section.sectionId IN :sectionIds ORDER BY s.seatId ASC")
    List<Seat> findBySectionSectionIdInOrderBySeatIdAscForUpdate(@Param("sectionIds") List<Long> sectionIds);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Seat s WHERE s.section.auditorium.auditoriumId = :auditoriumId ORDER BY s.seatId ASC")
    List<Seat> findBySectionAuditoriumAuditoriumIdOrderBySeatIdAscForUpdate(@Param("auditoriumId") Long auditoriumId);
}
