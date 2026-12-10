package com.cineswift.show.internal.repository;

import com.cineswift.show.api.model.ShowStatus;
import com.cineswift.show.internal.model.Show;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ShowRepository extends JpaRepository<Show, Long> {

    List<Show> findByScheduleId(Long scheduleId);

    boolean existsByScheduleId(Long scheduleId);

    boolean existsByScheduleIdAndMovieIdAndMovieReleaseId(Long scheduleId, Long movieId, Long movieReleaseId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Show s WHERE s.scheduleId = :scheduleId AND s.showStatus = :status ORDER BY s.showId ASC")
    List<Show> findByScheduleIdAndShowStatusOrderByShowIdAscForUpdate(
            @Param("scheduleId") Long scheduleId,
            @Param("status") ShowStatus status);

    boolean existsByAuditoriumId(Long auditoriumId);

    boolean existsByAuditoriumIdInAndShowStatus(List<Long> auditoriumIds, ShowStatus showStatus);

    @Query("SELECT CASE WHEN COUNT(s) > 0 THEN true ELSE false END " +
           "FROM Show s WHERE s.movieId = :movieId AND s.showStatus = :showStatus")
    boolean existsByMovieIdAndShowStatus(
            @Param("movieId") Long movieId,
            @Param("showStatus") ShowStatus showStatus);

    @Query("SELECT CASE WHEN COUNT(s) > 0 THEN true ELSE false END " +
           "FROM Show s WHERE s.movieId = :movieId AND s.movieReleaseId = :movieReleaseId AND s.showStatus = :showStatus")
    boolean existsByMovieIdAndMovieReleaseIdAndShowStatus(
            @Param("movieId") Long movieId,
            @Param("movieReleaseId") Long movieReleaseId,
            @Param("showStatus") ShowStatus showStatus);

    @Query("SELECT CASE WHEN COUNT(s) > 0 THEN true ELSE false END " +
           "FROM Show s WHERE s.projectionId = :projectionId AND s.showStatus = :showStatus")
    boolean existsByProjectionIdAndShowStatus(
            @Param("projectionId") Long projectionId,
            @Param("showStatus") ShowStatus showStatus);

    @Query("SELECT s.showId FROM Show s WHERE s.auditoriumId IN :auditoriumIds")
    List<Long> findShowIdsByAuditoriumIds(@Param("auditoriumIds") List<Long> auditoriumIds);

    List<Show> findByAuditoriumIdAndShowStatusNotAndShowDateBetween(
            Long auditoriumId,
            ShowStatus showStatus,
            LocalDate fromDate,
            LocalDate toDate
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Show s WHERE s.showId = :showId")
    Optional<Show> findAndLockByIdForUpdate(@Param("showId") Long showId);

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("SELECT s FROM Show s WHERE s.showId = :showId")
    Optional<Show> findAndLockByIdForShare(@Param("showId") Long showId);

    @Query("SELECT s.showId FROM Show s WHERE s.showId > :afterShowId AND s.showStatus = :status AND " +
           "(s.showDate < :currentDate OR (s.showDate = :currentDate AND s.showStartTime <= :currentTime)) " +
           "ORDER BY s.showId ASC")
    List<Long> findCandidateShowIdsForCompletionKeyset(
            @Param("afterShowId") Long afterShowId,
            @Param("status") ShowStatus status,
            @Param("currentDate") LocalDate currentDate,
            @Param("currentTime") java.time.LocalTime currentTime,
            org.springframework.data.domain.Pageable pageable
    );
}
