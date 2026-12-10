package com.cineswift.schedule.internal.repository;

import com.cineswift.schedule.internal.model.ScheduleMovieRelease;
import com.cineswift.schedule.internal.model.ScheduleMovieReleaseId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ScheduleMovieReleaseRepository extends JpaRepository<ScheduleMovieRelease, ScheduleMovieReleaseId> {

    List<ScheduleMovieRelease> findByIdScheduleId(Long scheduleId);

    boolean existsByIdScheduleIdAndIdMovieIdAndIdMovieReleaseId(Long scheduleId, Long movieId, Long movieReleaseId);

    Optional<ScheduleMovieRelease> findByIdScheduleIdAndIdMovieIdAndIdMovieReleaseId(Long scheduleId, Long movieId, Long movieReleaseId);

    void deleteByIdScheduleId(Long scheduleId);

    void deleteByIdScheduleIdAndIdMovieIdAndIdMovieReleaseId(Long scheduleId, Long movieId, Long movieReleaseId);
}
