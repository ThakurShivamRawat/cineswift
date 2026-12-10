package com.cineswift.movie.internal.repository;

import com.cineswift.movie.api.model.GenreStatus;
import com.cineswift.movie.internal.model.Genre;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface GenreRepository extends JpaRepository<Genre, Long> {

    Optional<Genre> findByGenreNameIgnoreCase(String genreName);

    boolean existsByGenreNameIgnoreCase(String genreName);

    boolean existsByGenreNameIgnoreCaseAndGenreIdNot(String genreName, Long genreId);

    @Query("SELECT CASE WHEN COUNT(g) > 0 THEN true ELSE false END FROM Genre g WHERE LOWER(TRIM(g.genreName)) = LOWER(TRIM(:name))")
    boolean existsByNormalizedName(@Param("name") String name);

    @Query("SELECT CASE WHEN COUNT(g) > 0 THEN true ELSE false END FROM Genre g WHERE LOWER(TRIM(g.genreName)) = LOWER(TRIM(:name)) AND g.genreId != :genreId")
    boolean existsByNormalizedNameAndGenreIdNot(@Param("name") String name, @Param("genreId") Long genreId);

    @Query("SELECT g FROM Genre g ORDER BY g.genreName ASC, g.genreId ASC")
    List<Genre> findAllOrdered();

    @Query("SELECT g FROM Genre g WHERE g.genreStatus = :status ORDER BY g.genreName ASC, g.genreId ASC")
    List<Genre> findByGenreStatusOrdered(@Param("status") GenreStatus status);
}
