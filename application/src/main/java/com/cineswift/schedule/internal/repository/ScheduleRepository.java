package com.cineswift.schedule.internal.repository;

import com.cineswift.schedule.internal.model.Schedule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ScheduleRepository extends JpaRepository<Schedule, Long> {

    boolean existsByTheatreIdAndFromDateAndToDate(Long theatreId, LocalDate fromDate, LocalDate toDate);

    Optional<Schedule> findByTheatreIdAndFromDateAndToDate(Long theatreId, LocalDate fromDate, LocalDate toDate);

    @Query("SELECT (COUNT(s) > 0) FROM Schedule s WHERE s.theatreId = :theatreId AND s.fromDate <= :toDate AND s.toDate >= :fromDate")
    boolean existsOverlappingSchedule(
            @Param("theatreId") Long theatreId,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate);

    @Query("SELECT (COUNT(s) > 0) FROM Schedule s WHERE s.theatreId = :theatreId AND s.scheduleId <> :excludeScheduleId AND s.fromDate <= :toDate AND s.toDate >= :fromDate")
    boolean existsOverlappingScheduleExcluding(
            @Param("theatreId") Long theatreId,
            @Param("excludeScheduleId") Long excludeScheduleId,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate);

    List<Schedule> findByTheatreId(Long theatreId);

    List<Schedule> findByTheatreIdAndScheduleStatus(
            Long theatreId,
            com.cineswift.schedule.api.model.ScheduleStatus scheduleStatus);

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("SELECT s FROM Schedule s WHERE s.scheduleId = :scheduleId")
    Optional<Schedule> findByIdForShare(@Param("scheduleId") Long scheduleId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Schedule s WHERE s.scheduleId = :scheduleId")
    Optional<Schedule> findByIdForUpdate(@Param("scheduleId") Long scheduleId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Schedule s WHERE s.theatreId IN :theatreIds ORDER BY s.scheduleId ASC")
    List<Schedule> findByTheatreIdInOrderByScheduleIdAscForUpdate(@Param("theatreIds") List<Long> theatreIds);

    @Query("SELECT s.scheduleId FROM Schedule s WHERE s.scheduleId > :afterScheduleId AND s.toDate < :currentDate AND s.scheduleStatus IN :statuses ORDER BY s.scheduleId ASC")
    List<Long> findCandidateScheduleIdsForExpirationKeyset(
            @Param("afterScheduleId") Long afterScheduleId,
            @Param("currentDate") LocalDate currentDate,
            @Param("statuses") java.util.Collection<com.cineswift.schedule.api.model.ScheduleStatus> statuses,
            org.springframework.data.domain.Pageable pageable
    );
}
