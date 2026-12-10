package com.cineswift.booking.internal.repository;

import com.cineswift.booking.internal.entity.ShowSectionPrice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ShowSectionPriceRepository extends JpaRepository<ShowSectionPrice, Long> {

    List<ShowSectionPrice> findByShowId(Long showId);

    List<ShowSectionPrice> findByShowIdOrderBySectionIdAsc(Long showId);

    Optional<ShowSectionPrice> findByShowIdAndSectionId(Long showId, Long sectionId);

    boolean existsByShowId(Long showId);

    void deleteByShowId(Long showId);
}

