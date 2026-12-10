package com.cineswift.movie.internal.repository;

import com.cineswift.movie.internal.model.MovieProjection;
import com.cineswift.movie.internal.model.MovieProjectionId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface MovieProjectionRepository extends JpaRepository<MovieProjection, MovieProjectionId> {

    List<MovieProjection> findByIdMovieId(Long movieId);

    @Query("SELECT mp FROM MovieProjection mp JOIN FETCH mp.projection p WHERE mp.id.movieId = :movieId ORDER BY p.projectionName ASC, p.projectionId ASC")
    List<MovieProjection> findByMovieIdOrdered(@Param("movieId") Long movieId);

    boolean existsByIdMovieIdAndIdProjectionId(Long movieId, Long projectionId);

    boolean existsByIdProjectionId(Long projectionId);

    void deleteByIdMovieIdAndIdProjectionId(Long movieId, Long projectionId);

    void deleteByIdMovieId(Long movieId);
}
