package com.cineswift.movie;

import com.cineswift.movie.api.dto.CertificateResponse;
import com.cineswift.movie.api.dto.GenreResponse;
import com.cineswift.movie.api.dto.LanguageResponse;
import com.cineswift.movie.api.dto.MovieReleaseResponse;
import com.cineswift.movie.api.dto.MovieResponse;
import com.cineswift.movie.api.dto.ProjectionResponse;
import com.cineswift.movie.internal.mapper.CertificateMapper;
import com.cineswift.movie.internal.mapper.GenreMapper;
import com.cineswift.movie.internal.mapper.LanguageMapper;
import com.cineswift.movie.internal.mapper.MovieMapper;
import com.cineswift.movie.internal.mapper.MovieReleaseMapper;
import com.cineswift.movie.internal.mapper.ProjectionMapper;
import com.cineswift.movie.internal.model.Certificate;
import com.cineswift.movie.internal.model.Genre;
import com.cineswift.movie.internal.model.Language;
import com.cineswift.movie.internal.model.Movie;
import com.cineswift.movie.internal.model.MovieRelease;
import com.cineswift.movie.internal.model.MovieReleaseId;
import com.cineswift.movie.internal.model.Projection;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDate;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class ProjectionMapperTest {

    @Autowired
    private ProjectionMapper projectionMapper;

    @Autowired
    private MovieMapper movieMapper;

    @Autowired
    private MovieReleaseMapper movieReleaseMapper;

    @Autowired
    private GenreMapper genreMapper;

    @Autowired
    private LanguageMapper languageMapper;

    @Autowired
    private CertificateMapper certificateMapper;

    @Test
    @DisplayName("ProjectionMapper maps Projection entity to ProjectionResponse DTO")
    void mapsProjection() {
        Projection projection = Projection.builder().projectionId(1L).projectionName("IMAX").projectionStatus(com.cineswift.movie.api.model.ProjectionStatus.ACTIVE).build();
        ProjectionResponse res = projectionMapper.toResponse(projection);
        assertThat(res.getProjectionId()).isEqualTo(1L);
        assertThat(res.getProjectionName()).isEqualTo("IMAX");
        assertThat(res.getProjectionStatus()).isEqualTo(com.cineswift.movie.api.model.ProjectionStatus.ACTIVE);
    }

    @Test
    @DisplayName("GenreMapper, LanguageMapper, and CertificateMapper map entities to DTOs")
    void mapsMasters() {
        Genre genre = Genre.builder().genreId(1L).genreName("Action").build();
        GenreResponse genreRes = genreMapper.toResponse(genre);
        assertThat(genreRes.getGenreId()).isEqualTo(1L);
        assertThat(genreRes.getGenreName()).isEqualTo("Action");

        Language lang = Language.builder().languageId(2L).languageName("English").build();
        LanguageResponse langRes = languageMapper.toResponse(lang);
        assertThat(langRes.getLanguageId()).isEqualTo(2L);
        assertThat(langRes.getLanguageName()).isEqualTo("English");

        Certificate cert = Certificate.builder().certificateId(3L).certificateSymbol("U").build();
        CertificateResponse certRes = certificateMapper.toResponse(cert);
        assertThat(certRes.getCertificateId()).isEqualTo(3L);
        assertThat(certRes.getCertificateSymbol()).isEqualTo("U");
    }

    @Test
    @DisplayName("MovieMapper maps Movie entity with genres correctly")
    void mapsMovie() {
        Genre genre = Genre.builder().genreId(1L).genreName("Action").build();
        Movie movie = Movie.builder()
                .movieId(10L)
                .movieTitle("The Dark Knight")
                .movieDescription("Batman faces Joker")
                .genres(Set.of(genre))
                .build();

        MovieResponse res = movieMapper.toResponse(movie);
        assertThat(res.getMovieId()).isEqualTo(10L);
        assertThat(res.getMovieTitle()).isEqualTo("The Dark Knight");
        assertThat(res.getGenres()).hasSize(1);
    }

    @Test
    @DisplayName("MovieReleaseMapper maps MovieRelease with composite ID correctly")
    void mapsMovieRelease() {
        Movie movie = Movie.builder().movieId(10L).build();
        Language lang = Language.builder().languageId(2L).languageName("English").build();
        Certificate cert = Certificate.builder().certificateId(3L).certificateSymbol("UA").build();

        MovieRelease release = MovieRelease.builder()
                .id(new MovieReleaseId(10L, 1L))
                .movie(movie)
                .language(lang)
                .certificate(cert)
                .movieDuration(152)
                .releaseDate(LocalDate.of(2026, 7, 18))
                .build();

        MovieReleaseResponse res = movieReleaseMapper.toResponse(release);
        assertThat(res.getMovieId()).isEqualTo(10L);
        assertThat(res.getMovieReleaseId()).isEqualTo(1L);
        assertThat(res.getMovieDuration()).isEqualTo(152);
    }
}
