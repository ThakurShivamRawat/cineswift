package com.cineswift.movie;

import com.cineswift.movie.api.dto.CreateMovieRequest;
import com.cineswift.movie.api.dto.MovieResponse;
import com.cineswift.movie.api.dto.UpdateMovieRequest;
import com.cineswift.movie.api.exception.GenreNotFoundException;
import com.cineswift.movie.api.exception.MovieDependencyConflictException;
import com.cineswift.movie.api.exception.MovieNotFoundException;
import com.cineswift.movie.internal.mapper.MovieMapper;
import com.cineswift.movie.internal.model.Genre;
import com.cineswift.movie.internal.model.Movie;
import com.cineswift.movie.internal.repository.GenreRepository;
import com.cineswift.movie.internal.repository.MovieProjectionRepository;
import com.cineswift.movie.internal.repository.MovieReleaseRepository;
import com.cineswift.movie.internal.repository.MovieRepository;
import com.cineswift.movie.internal.service.MovieServiceImpl;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MovieServiceTest {

    @Mock
    private MovieRepository movieRepository;

    @Mock
    private MovieReleaseRepository movieReleaseRepository;

    @Mock
    private GenreRepository genreRepository;

    @Mock
    private MovieProjectionRepository movieProjectionRepository;

    @Mock
    private MovieMapper movieMapper;

    @Mock
    private com.cineswift.movie.internal.validation.PosterUrlValidator posterUrlValidator;

    @Mock
    private com.cineswift.movie.internal.validation.YouTubeTrailerValidator youtubeTrailerValidator;

    @Mock
    private com.cineswift.movie.internal.service.YouTubeTrailerService youtubeTrailerService;

    @Mock
    private com.cineswift.movie.api.spi.MovieDeactivationGuard movieDeactivationGuard;

    @InjectMocks
    private MovieServiceImpl movieService;

    @Test
    @DisplayName("createMovie succeeds with valid genres and title")
    void createMovieSuccess() {
        CreateMovieRequest req = CreateMovieRequest.builder()
                .movieTitle("Interstellar")
                .movieDescription("Sci-Fi Epic")
                .genreIds(Set.of(1L))
                .build();

        Genre genre = Genre.builder().genreId(1L).genreName("Sci-Fi").build();
        Movie saved = Movie.builder().movieId(10L).movieTitle("Interstellar").build();
        MovieResponse res = MovieResponse.builder().movieId(10L).movieTitle("Interstellar").build();

        when(genreRepository.findAllById(Set.of(1L))).thenReturn(List.of(genre));
        when(movieRepository.save(any(Movie.class))).thenReturn(saved);
        when(movieMapper.toResponse(saved)).thenReturn(res);

        MovieResponse actual = movieService.createMovie(req);

        assertThat(actual.getMovieId()).isEqualTo(10L);
    }

    @Test
    @DisplayName("createMovie throws GenreNotFoundException when genreId does not exist")
    void createMovieMissingGenreThrows() {
        CreateMovieRequest req = CreateMovieRequest.builder()
                .movieTitle("Interstellar")
                .genreIds(Set.of(99L))
                .build();

        when(genreRepository.findAllById(Set.of(99L))).thenReturn(List.of());

        assertThatThrownBy(() -> movieService.createMovie(req))
                .isInstanceOf(GenreNotFoundException.class);
    }

    @Test
    @DisplayName("createMovie throws IllegalArgumentException for empty title")
    void createMovieEmptyTitleThrows() {
        CreateMovieRequest req = CreateMovieRequest.builder()
                .movieTitle("   ")
                .build();

        assertThatThrownBy(() -> movieService.createMovie(req))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Movie title cannot be empty");
    }

    @Test
    @DisplayName("deleteMovie throws MovieDependencyConflictException when releases exist")
    void deleteMovieWithReleasesThrows() {
        Movie movie = Movie.builder().movieId(10L).build();
        when(movieRepository.findById(10L)).thenReturn(Optional.of(movie));
        when(movieReleaseRepository.existsByIdMovieId(10L)).thenReturn(true);

        assertThatThrownBy(() -> movieService.deleteMovie(10L))
                .isInstanceOf(MovieDependencyConflictException.class);
    }

    @Test
    @DisplayName("deleteMovie translates fk_shows_movie_projection DataIntegrityViolationException to MovieDependencyConflictException")
    void deleteMovieTranslatesFkShowsMovieProjection() {
        Movie movie = Movie.builder().movieId(10L).build();
        when(movieRepository.findById(10L)).thenReturn(Optional.of(movie));
        when(movieReleaseRepository.existsByIdMovieId(10L)).thenReturn(false);

        SQLException sqlEx = new SQLException("fk_shows_movie_projection", "23503");
        ConstraintViolationException cve = new ConstraintViolationException("FK error", sqlEx, "fk_shows_movie_projection");
        DataIntegrityViolationException dive = new DataIntegrityViolationException("Constraint violation", cve);

        doThrow(dive).when(movieProjectionRepository).flush();

        assertThatThrownBy(() -> movieService.deleteMovie(10L))
                .isInstanceOf(MovieDependencyConflictException.class)
                .hasMessageContaining("existing shows reference its projections");
    }
}

