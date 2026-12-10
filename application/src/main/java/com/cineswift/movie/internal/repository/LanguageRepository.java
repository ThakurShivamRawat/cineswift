package com.cineswift.movie.internal.repository;

import com.cineswift.movie.api.model.LanguageStatus;
import com.cineswift.movie.internal.model.Language;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface LanguageRepository extends JpaRepository<Language, Long> {

    Optional<Language> findByLanguageNameIgnoreCase(String languageName);

    boolean existsByLanguageNameIgnoreCase(String languageName);

    boolean existsByLanguageNameIgnoreCaseAndLanguageIdNot(String languageName, Long languageId);

    @Query("SELECT CASE WHEN COUNT(l) > 0 THEN true ELSE false END FROM Language l WHERE LOWER(TRIM(l.languageName)) = LOWER(TRIM(:name))")
    boolean existsByNormalizedName(@Param("name") String name);

    @Query("SELECT CASE WHEN COUNT(l) > 0 THEN true ELSE false END FROM Language l WHERE LOWER(TRIM(l.languageName)) = LOWER(TRIM(:name)) AND l.languageId != :languageId")
    boolean existsByNormalizedNameAndLanguageIdNot(@Param("name") String name, @Param("languageId") Long languageId);

    @Query("SELECT l FROM Language l ORDER BY l.languageName ASC, l.languageId ASC")
    List<Language> findAllOrdered();

    @Query("SELECT l FROM Language l WHERE l.languageStatus = :status ORDER BY l.languageName ASC, l.languageId ASC")
    List<Language> findByLanguageStatusOrdered(@Param("status") LanguageStatus status);
}
