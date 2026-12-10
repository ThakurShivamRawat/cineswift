package com.cineswift.movie.internal.repository;

import com.cineswift.movie.api.model.MovieReleaseStatus;
import com.cineswift.movie.internal.model.MovieRelease;
import com.cineswift.movie.internal.model.MovieReleaseId;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface MovieReleaseRepository extends JpaRepository<MovieRelease, MovieReleaseId> {

    List<MovieRelease> findByIdMovieId(Long movieId);

    List<MovieRelease> findByIdMovieIdAndReleaseStatus(Long movieId, MovieReleaseStatus releaseStatus);

    Optional<MovieRelease> findByIdMovieIdAndIdMovieReleaseId(Long movieId, Long movieReleaseId);

    boolean existsByIdMovieId(Long movieId);

    boolean existsByLanguageLanguageId(Long languageId);

    boolean existsByCertificateCertificateId(Long certificateId);

    @Query("SELECT COALESCE(MAX(r.id.movieReleaseId), 0) + 1 FROM MovieRelease r WHERE r.id.movieId = :movieId")
    Long getNextReleaseId(@Param("movieId") Long movieId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT mr FROM MovieRelease mr WHERE mr.id.movieId = :movieId AND mr.id.movieReleaseId = :movieReleaseId")
    Optional<MovieRelease> findByIdForUpdate(@Param("movieId") Long movieId, @Param("movieReleaseId") Long movieReleaseId);

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("SELECT mr FROM MovieRelease mr WHERE mr.id.movieId = :movieId AND mr.id.movieReleaseId = :movieReleaseId")
    Optional<MovieRelease> findByIdForShare(@Param("movieId") Long movieId, @Param("movieReleaseId") Long movieReleaseId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT mr FROM MovieRelease mr WHERE mr.id.movieId = :movieId ORDER BY mr.id.movieReleaseId ASC")
    List<MovieRelease> findByMovieIdForUpdate(@Param("movieId") Long movieId);
}
