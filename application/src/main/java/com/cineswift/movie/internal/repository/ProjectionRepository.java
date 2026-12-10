package com.cineswift.movie.internal.repository;

import com.cineswift.movie.api.model.ProjectionStatus;
import com.cineswift.movie.internal.model.Projection;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ProjectionRepository extends JpaRepository<Projection, Long> {

    Optional<Projection> findByProjectionName(String projectionName);

    Optional<Projection> findByProjectionNameIgnoreCase(String projectionName);

    boolean existsByProjectionName(String projectionName);

    boolean existsByProjectionNameIgnoreCase(String projectionName);

    boolean existsByProjectionNameIgnoreCaseAndProjectionIdNot(String projectionName, Long projectionId);

    @Query("SELECT CASE WHEN COUNT(p) > 0 THEN true ELSE false END FROM Projection p WHERE LOWER(TRIM(p.projectionName)) = LOWER(TRIM(:name))")
    boolean existsByNormalizedName(@Param("name") String name);

    @Query("SELECT CASE WHEN COUNT(p) > 0 THEN true ELSE false END FROM Projection p WHERE LOWER(TRIM(p.projectionName)) = LOWER(TRIM(:name)) AND p.projectionId != :projectionId")
    boolean existsByNormalizedNameAndProjectionIdNot(@Param("name") String name, @Param("projectionId") Long projectionId);

    @Query("SELECT p FROM Projection p ORDER BY p.projectionName ASC, p.projectionId ASC")
    List<Projection> findAllOrdered();

    @Query("SELECT p FROM Projection p WHERE p.projectionStatus = :status ORDER BY p.projectionName ASC, p.projectionId ASC")
    List<Projection> findByProjectionStatusOrdered(@Param("status") ProjectionStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Projection p WHERE p.projectionId = :projectionId")
    Optional<Projection> findByIdForUpdate(@Param("projectionId") Long projectionId);

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("SELECT p FROM Projection p WHERE p.projectionId = :projectionId")
    Optional<Projection> findByIdForShare(@Param("projectionId") Long projectionId);
}
