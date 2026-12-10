package com.cineswift.theatre.internal.repository;

import com.cineswift.theatre.api.model.SectionStatus;
import com.cineswift.theatre.internal.model.Section;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SectionRepository extends JpaRepository<Section, Long> {

    List<Section> findByAuditoriumAuditoriumId(Long auditoriumId);

    List<Section> findByAuditoriumAuditoriumIdOrderBySectionIdAsc(Long auditoriumId);

    List<Section> findByAuditoriumAuditoriumIdAndSectionStatus(Long auditoriumId, SectionStatus sectionStatus);

    List<Section> findByAuditoriumAuditoriumIdAndSectionStatusOrderBySectionIdAsc(Long auditoriumId, SectionStatus sectionStatus);

    List<Section> findByAuditoriumAuditoriumIdAndSectionStatusNotOrderBySectionIdAsc(Long auditoriumId, SectionStatus sectionStatus);

    boolean existsByAuditoriumAuditoriumIdAndSectionName(Long auditoriumId, String sectionName);

    boolean existsByAuditoriumAuditoriumId(Long auditoriumId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Section s WHERE s.sectionId = :sectionId")
    Optional<Section> findByIdForUpdate(@Param("sectionId") Long sectionId);

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("SELECT s FROM Section s WHERE s.sectionId = :sectionId")
    Optional<Section> findByIdForShare(@Param("sectionId") Long sectionId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Section s WHERE s.auditorium.auditoriumId = :auditoriumId ORDER BY s.sectionId ASC")
    List<Section> findByAuditoriumAuditoriumIdOrderBySectionIdAscForUpdate(@Param("auditoriumId") Long auditoriumId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Section s WHERE s.auditorium.auditoriumId IN :auditoriumIds ORDER BY s.sectionId ASC")
    List<Section> findByAuditoriumAuditoriumIdInOrderBySectionIdAscForUpdate(@Param("auditoriumIds") List<Long> auditoriumIds);
}
