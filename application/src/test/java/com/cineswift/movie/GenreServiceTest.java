package com.cineswift.movie;

import com.cineswift.movie.api.dto.CreateGenreRequest;
import com.cineswift.movie.api.dto.GenreResponse;
import com.cineswift.movie.api.dto.UpdateGenreRequest;
import com.cineswift.movie.api.exception.DuplicateGenreException;
import com.cineswift.movie.api.exception.GenreDependencyConflictException;
import com.cineswift.movie.api.exception.GenreNotFoundException;
import com.cineswift.movie.api.model.GenreStatus;
import com.cineswift.movie.internal.mapper.GenreMapper;
import com.cineswift.movie.internal.model.Genre;
import com.cineswift.movie.internal.repository.GenreRepository;
import com.cineswift.movie.internal.repository.MovieRepository;
import com.cineswift.movie.internal.service.GenreServiceImpl;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GenreServiceTest {

    @Mock
    private GenreRepository genreRepository;

    @Mock
    private MovieRepository movieRepository;

    @Mock
    private GenreMapper genreMapper;

    @InjectMocks
    private GenreServiceImpl genreService;

    @Test
    @DisplayName("createGenre saves new genre with ACTIVE status")
    void createGenreSuccess() {
        CreateGenreRequest req = CreateGenreRequest.builder().genreName("  Action  ").build();
        Genre saved = Genre.builder().genreId(1L).genreName("Action").genreStatus(GenreStatus.ACTIVE).build();
        GenreResponse res = GenreResponse.builder().genreId(1L).genreName("Action").genreStatus(GenreStatus.ACTIVE).build();

        when(genreRepository.existsByNormalizedName("Action")).thenReturn(false);
        when(genreRepository.saveAndFlush(any(Genre.class))).thenReturn(saved);
        when(genreMapper.toResponse(saved)).thenReturn(res);

        GenreResponse actual = genreService.createGenre(req);

        assertThat(actual.getGenreName()).isEqualTo("Action");
        assertThat(actual.getGenreStatus()).isEqualTo(GenreStatus.ACTIVE);
    }

    @Test
    @DisplayName("createGenre throws DuplicateGenreException when pre-check finds duplicate")
    void createGenreDuplicatePreCheckThrows() {
        CreateGenreRequest req = CreateGenreRequest.builder().genreName("Action").build();
        when(genreRepository.existsByNormalizedName("Action")).thenReturn(true);

        assertThatThrownBy(() -> genreService.createGenre(req))
                .isInstanceOf(DuplicateGenreException.class);
    }

    @Test
    @DisplayName("createGenre throws DuplicateGenreException on unique constraint violation")
    void createGenreDataIntegrityViolationThrows() {
        CreateGenreRequest req = CreateGenreRequest.builder().genreName("Action").build();
        when(genreRepository.existsByNormalizedName("Action")).thenReturn(false);
        when(genreRepository.saveAndFlush(any(Genre.class)))
                .thenThrow(new DataIntegrityViolationException("violates unique constraint \"uk_genres_normalized_name\""));

        assertThatThrownBy(() -> genreService.createGenre(req))
                .isInstanceOf(DuplicateGenreException.class);
    }

    @Test
    @DisplayName("getGenreById returns ACTIVE genre for non-admin")
    void getGenreByIdActiveForNonAdmin() {
        Genre genre = Genre.builder().genreId(1L).genreName("Comedy").genreStatus(GenreStatus.ACTIVE).build();
        GenreResponse res = GenreResponse.builder().genreId(1L).genreName("Comedy").genreStatus(GenreStatus.ACTIVE).build();

        when(genreRepository.findById(1L)).thenReturn(Optional.of(genre));
        when(genreMapper.toResponse(genre)).thenReturn(res);

        GenreResponse actual = genreService.getGenreById(1L, false);
        assertThat(actual.getGenreId()).isEqualTo(1L);
    }

    @Test
    @DisplayName("getGenreById throws GenreNotFoundException for INACTIVE genre when caller is non-admin")
    void getGenreByIdInactiveForNonAdminThrows() {
        Genre genre = Genre.builder().genreId(1L).genreName("Comedy").genreStatus(GenreStatus.INACTIVE).build();
        when(genreRepository.findById(1L)).thenReturn(Optional.of(genre));

        assertThatThrownBy(() -> genreService.getGenreById(1L, false))
                .isInstanceOf(GenreNotFoundException.class);
    }

    @Test
    @DisplayName("getGenreById returns INACTIVE genre when caller is admin")
    void getGenreByIdInactiveForAdmin() {
        Genre genre = Genre.builder().genreId(1L).genreName("Comedy").genreStatus(GenreStatus.INACTIVE).build();
        GenreResponse res = GenreResponse.builder().genreId(1L).genreName("Comedy").genreStatus(GenreStatus.INACTIVE).build();

        when(genreRepository.findById(1L)).thenReturn(Optional.of(genre));
        when(genreMapper.toResponse(genre)).thenReturn(res);

        GenreResponse actual = genreService.getGenreById(1L, true);
        assertThat(actual.getGenreId()).isEqualTo(1L);
        assertThat(actual.getGenreStatus()).isEqualTo(GenreStatus.INACTIVE);
    }

    @Test
    @DisplayName("getAllGenres returns only active genres for non-admin")
    void getAllGenresNonAdmin() {
        Genre genre = Genre.builder().genreId(1L).genreName("Sci-Fi").genreStatus(GenreStatus.ACTIVE).build();
        GenreResponse res = GenreResponse.builder().genreId(1L).genreName("Sci-Fi").genreStatus(GenreStatus.ACTIVE).build();

        when(genreRepository.findByGenreStatusOrdered(GenreStatus.ACTIVE)).thenReturn(List.of(genre));
        when(genreMapper.toResponseList(List.of(genre))).thenReturn(List.of(res));

        List<GenreResponse> actual = genreService.getAllGenres(false);
        assertThat(actual).hasSize(1);
    }

    @Test
    @DisplayName("getAllGenres returns all genres for admin")
    void getAllGenresAdmin() {
        Genre active = Genre.builder().genreId(1L).genreName("Action").genreStatus(GenreStatus.ACTIVE).build();
        Genre inactive = Genre.builder().genreId(2L).genreName("Western").genreStatus(GenreStatus.INACTIVE).build();
        List<Genre> all = List.of(active, inactive);
        GenreResponse res1 = GenreResponse.builder().genreId(1L).genreName("Action").genreStatus(GenreStatus.ACTIVE).build();
        GenreResponse res2 = GenreResponse.builder().genreId(2L).genreName("Western").genreStatus(GenreStatus.INACTIVE).build();

        when(genreRepository.findAllOrdered()).thenReturn(all);
        when(genreMapper.toResponseList(all)).thenReturn(List.of(res1, res2));

        List<GenreResponse> actual = genreService.getAllGenres(true);
        assertThat(actual).hasSize(2);
    }

    @Test
    @DisplayName("updateGenre succeeds and preserves status")
    void updateGenreSuccess() {
        Genre genre = Genre.builder().genreId(1L).genreName("Old Name").genreStatus(GenreStatus.ACTIVE).build();
        Genre updated = Genre.builder().genreId(1L).genreName("New Name").genreStatus(GenreStatus.ACTIVE).build();
        GenreResponse res = GenreResponse.builder().genreId(1L).genreName("New Name").genreStatus(GenreStatus.ACTIVE).build();

        when(genreRepository.findById(1L)).thenReturn(Optional.of(genre));
        when(genreRepository.existsByNormalizedNameAndGenreIdNot("New Name", 1L)).thenReturn(false);
        when(genreRepository.saveAndFlush(genre)).thenReturn(updated);
        when(genreMapper.toResponse(updated)).thenReturn(res);

        GenreResponse actual = genreService.updateGenre(1L, UpdateGenreRequest.builder().genreName("  New Name  ").build());
        assertThat(actual.getGenreName()).isEqualTo("New Name");
    }

    @Test
    @DisplayName("updateGenre throws DuplicateGenreException when target name is taken")
    void updateGenreDuplicateThrows() {
        Genre genre = Genre.builder().genreId(1L).genreName("Old Name").genreStatus(GenreStatus.ACTIVE).build();
        when(genreRepository.findById(1L)).thenReturn(Optional.of(genre));
        when(genreRepository.existsByNormalizedNameAndGenreIdNot("Taken Name", 1L)).thenReturn(true);

        assertThatThrownBy(() -> genreService.updateGenre(1L, UpdateGenreRequest.builder().genreName("Taken Name").build()))
                .isInstanceOf(DuplicateGenreException.class);
    }

    @Test
    @DisplayName("deactivateGenre transitions ACTIVE genre to INACTIVE")
    void deactivateGenreSuccess() {
        Genre genre = Genre.builder().genreId(1L).genreName("Drama").genreStatus(GenreStatus.ACTIVE).build();
        when(genreRepository.findById(1L)).thenReturn(Optional.of(genre));

        genreService.deactivateGenre(1L);

        assertThat(genre.getGenreStatus()).isEqualTo(GenreStatus.INACTIVE);
        verify(genreRepository).saveAndFlush(genre);
    }

    @Test
    @DisplayName("deactivateGenre is idempotent when already INACTIVE")
    void deactivateGenreIdempotent() {
        Genre genre = Genre.builder().genreId(1L).genreName("Drama").genreStatus(GenreStatus.INACTIVE).build();
        when(genreRepository.findById(1L)).thenReturn(Optional.of(genre));

        genreService.deactivateGenre(1L);

        verify(genreRepository, never()).saveAndFlush(genre);
    }

    @Test
    @DisplayName("reactivateGenre transitions INACTIVE genre to ACTIVE")
    void reactivateGenreSuccess() {
        Genre genre = Genre.builder().genreId(1L).genreName("Drama").genreStatus(GenreStatus.INACTIVE).build();
        Genre saved = Genre.builder().genreId(1L).genreName("Drama").genreStatus(GenreStatus.ACTIVE).build();
        GenreResponse res = GenreResponse.builder().genreId(1L).genreName("Drama").genreStatus(GenreStatus.ACTIVE).build();

        when(genreRepository.findById(1L)).thenReturn(Optional.of(genre));
        when(genreRepository.saveAndFlush(genre)).thenReturn(saved);
        when(genreMapper.toResponse(saved)).thenReturn(res);

        GenreResponse actual = genreService.reactivateGenre(1L);

        assertThat(actual.getGenreStatus()).isEqualTo(GenreStatus.ACTIVE);
        verify(genreRepository).saveAndFlush(genre);
    }

    @Test
    @DisplayName("reactivateGenre is idempotent when already ACTIVE")
    void reactivateGenreIdempotent() {
        Genre genre = Genre.builder().genreId(1L).genreName("Drama").genreStatus(GenreStatus.ACTIVE).build();
        GenreResponse res = GenreResponse.builder().genreId(1L).genreName("Drama").genreStatus(GenreStatus.ACTIVE).build();

        when(genreRepository.findById(1L)).thenReturn(Optional.of(genre));
        when(genreMapper.toResponse(genre)).thenReturn(res);

        GenreResponse actual = genreService.reactivateGenre(1L);

        assertThat(actual.getGenreStatus()).isEqualTo(GenreStatus.ACTIVE);
        verify(genreRepository, never()).saveAndFlush(genre);
    }

    @Test
    @DisplayName("deleteGenre succeeds when no movies reference the genre")
    void deleteGenreSuccess() {
        Genre genre = Genre.builder().genreId(1L).build();
        when(genreRepository.findById(1L)).thenReturn(Optional.of(genre));
        when(movieRepository.existsByGenresGenreId(1L)).thenReturn(false);

        genreService.deleteGenre(1L);

        verify(genreRepository).delete(genre);
        verify(genreRepository).flush();
    }

    @Test
    @DisplayName("deleteGenre throws GenreDependencyConflictException when movies reference it")
    void deleteGenreConflictThrows() {
        Genre genre = Genre.builder().genreId(1L).build();
        when(genreRepository.findById(1L)).thenReturn(Optional.of(genre));
        when(movieRepository.existsByGenresGenreId(1L)).thenReturn(true);

        assertThatThrownBy(() -> genreService.deleteGenre(1L))
                .isInstanceOf(GenreDependencyConflictException.class);
    }
}
