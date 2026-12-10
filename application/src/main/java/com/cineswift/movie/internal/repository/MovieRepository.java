package com.cineswift.movie.internal.repository;

import com.cineswift.movie.api.model.MovieStatus;
import com.cineswift.movie.internal.model.Movie;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface MovieRepository extends JpaRepository<Movie, Long>, JpaSpecificationExecutor<Movie> {

    boolean existsByGenresGenreId(Long genreId);

    Page<Movie> findByMovieStatus(MovieStatus movieStatus, Pageable pageable);

    @Query(value = "SELECT DISTINCT m FROM Movie m JOIN m.genres g WHERE g.genreId = :genreId",
           countQuery = "SELECT COUNT(DISTINCT m) FROM Movie m JOIN m.genres g WHERE g.genreId = :genreId")
    Page<Movie> findByGenreId(@Param("genreId") Long genreId, Pageable pageable);

    @Query(value = "SELECT DISTINCT m FROM Movie m JOIN m.genres g WHERE m.movieStatus = :status AND g.genreId = :genreId",
           countQuery = "SELECT COUNT(DISTINCT m) FROM Movie m JOIN m.genres g WHERE m.movieStatus = :status AND g.genreId = :genreId")
    Page<Movie> findByMovieStatusAndGenreId(@Param("status") MovieStatus status, @Param("genreId") Long genreId, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM Movie m WHERE m.movieId = :movieId")
    Optional<Movie> findByIdForUpdate(@Param("movieId") Long movieId);

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("SELECT m FROM Movie m WHERE m.movieId = :movieId")
    Optional<Movie> findByIdForShare(@Param("movieId") Long movieId);
}
