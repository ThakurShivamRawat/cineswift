package com.cineswift.movie.internal.repository;

import com.cineswift.movie.internal.model.MoviePoster;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface MoviePosterRepository extends JpaRepository<MoviePoster, Long> {

    List<MoviePoster> findByMovieMovieIdOrderByPosterIdAsc(Long movieId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM MoviePoster p WHERE p.posterId = :posterId")
    Optional<MoviePoster> findByIdForUpdate(@Param("posterId") Long posterId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM MoviePoster p WHERE p.posterId = :posterId AND p.movie.movieId = :movieId")
    Optional<MoviePoster> findByPosterIdAndMovieIdForUpdate(@Param("posterId") Long posterId, @Param("movieId") Long movieId);

    boolean existsByMovieMovieIdAndPosterUrl(Long movieId, String posterUrl);

    void deleteByMovieMovieId(Long movieId);
}
