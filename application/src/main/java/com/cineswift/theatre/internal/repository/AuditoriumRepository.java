package com.cineswift.theatre.internal.repository;

import com.cineswift.theatre.api.model.AuditoriumStatus;
import com.cineswift.theatre.internal.model.Auditorium;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface AuditoriumRepository extends JpaRepository<Auditorium, Long> {

    List<Auditorium> findByTheatreTheatreId(Long theatreId);

    List<Auditorium> findByTheatreTheatreIdOrderByAuditoriumIdAsc(Long theatreId);

    List<Auditorium> findByTheatreTheatreIdAndAuditoriumStatus(Long theatreId, AuditoriumStatus auditoriumStatus);

    List<Auditorium> findByTheatreTheatreIdAndAuditoriumStatusOrderByAuditoriumIdAsc(Long theatreId, AuditoriumStatus auditoriumStatus);

    List<Auditorium> findByTheatreTheatreIdAndAuditoriumStatusNotOrderByAuditoriumIdAsc(Long theatreId, AuditoriumStatus auditoriumStatus);

    boolean existsByTheatreTheatreIdAndAuditoriumName(Long theatreId, String auditoriumName);

    boolean existsByTheatreTheatreId(Long theatreId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Auditorium a WHERE a.auditoriumId = :auditoriumId")
    Optional<Auditorium> findByIdForUpdate(@Param("auditoriumId") Long auditoriumId);

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("SELECT a FROM Auditorium a WHERE a.auditoriumId = :auditoriumId")
    Optional<Auditorium> findByIdForShare(@Param("auditoriumId") Long auditoriumId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Auditorium a WHERE a.theatre.theatreId = :theatreId ORDER BY a.auditoriumId ASC")
    List<Auditorium> findByTheatreTheatreIdOrderByAuditoriumIdAscForUpdate(@Param("theatreId") Long theatreId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Auditorium a WHERE a.theatre.theatreId IN :theatreIds ORDER BY a.auditoriumId ASC")
    List<Auditorium> findByTheatreTheatreIdInOrderByAuditoriumIdAscForUpdate(@Param("theatreIds") List<Long> theatreIds);

    @Query("SELECT a.auditoriumId FROM Auditorium a WHERE a.theatre.theatreId = :theatreId ORDER BY a.auditoriumId ASC")
    List<Long> findAuditoriumIdsByTheatreId(@Param("theatreId") Long theatreId);
}
