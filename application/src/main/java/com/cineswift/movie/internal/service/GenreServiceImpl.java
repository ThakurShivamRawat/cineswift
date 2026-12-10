package com.cineswift.movie.internal.service;

import com.cineswift.common.util.DatabaseConstraintUtils;
import com.cineswift.movie.api.dto.CreateGenreRequest;
import com.cineswift.movie.api.dto.GenreResponse;
import com.cineswift.movie.api.dto.UpdateGenreRequest;
import com.cineswift.movie.api.exception.DuplicateGenreException;
import com.cineswift.movie.api.exception.GenreDependencyConflictException;
import com.cineswift.movie.api.exception.GenreNotFoundException;
import com.cineswift.movie.api.model.GenreStatus;
import com.cineswift.movie.api.service.GenreService;
import com.cineswift.movie.internal.mapper.GenreMapper;
import com.cineswift.movie.internal.model.Genre;
import com.cineswift.movie.internal.repository.GenreRepository;
import com.cineswift.movie.internal.repository.MovieRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class GenreServiceImpl implements GenreService {

    private final GenreRepository genreRepository;
    private final MovieRepository movieRepository;
    private final GenreMapper genreMapper;

    @Override
    @Transactional
    public GenreResponse createGenre(CreateGenreRequest request) {
        String name = request.getGenreName().trim();
        if (genreRepository.existsByNormalizedName(name)) {
            throw new DuplicateGenreException(name);
        }

        Genre genre = Genre.builder()
                .genreName(name)
                .genreStatus(GenreStatus.ACTIVE)
                .build();

        try {
            Genre saved = genreRepository.saveAndFlush(genre);
            log.info("Created genre id: {}, name: {}", saved.getGenreId(), saved.getGenreName());
            return genreMapper.toResponse(saved);
        } catch (DataIntegrityViolationException ex) {
            if (DatabaseConstraintUtils.isConstraintViolation(ex, "uk_genres_normalized_name", "genre_name")) {
                throw new DuplicateGenreException(name);
            }
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public GenreResponse getGenreById(Long genreId) {
        return getGenreById(genreId, false);
    }

    @Override
    @Transactional(readOnly = true)
    public GenreResponse getGenreById(Long genreId, boolean isAdmin) {
        Genre genre = genreRepository.findById(genreId)
                .orElseThrow(() -> new GenreNotFoundException(genreId));
        if (!isAdmin && genre.getGenreStatus() == GenreStatus.INACTIVE) {
            throw new GenreNotFoundException(genreId);
        }
        return genreMapper.toResponse(genre);
    }

    @Override
    @Transactional(readOnly = true)
    public List<GenreResponse> getAllGenres() {
        return getAllGenres(false);
    }

    @Override
    @Transactional(readOnly = true)
    public List<GenreResponse> getAllGenres(boolean isAdmin) {
        List<Genre> genres = isAdmin
                ? genreRepository.findAllOrdered()
                : genreRepository.findByGenreStatusOrdered(GenreStatus.ACTIVE);
        return genreMapper.toResponseList(genres);
    }

    @Override
    @Transactional
    public GenreResponse updateGenre(Long genreId, UpdateGenreRequest request) {
        Genre genre = genreRepository.findById(genreId)
                .orElseThrow(() -> new GenreNotFoundException(genreId));

        String name = request.getGenreName().trim();
        if (genreRepository.existsByNormalizedNameAndGenreIdNot(name, genreId)) {
            throw new DuplicateGenreException(name);
        }

        genre.setGenreName(name);
        try {
            Genre updated = genreRepository.saveAndFlush(genre);
            log.info("Updated genre id: {}, name: {}", updated.getGenreId(), updated.getGenreName());
            return genreMapper.toResponse(updated);
        } catch (DataIntegrityViolationException ex) {
            if (DatabaseConstraintUtils.isConstraintViolation(ex, "uk_genres_normalized_name", "genre_name")) {
                throw new DuplicateGenreException(name);
            }
            throw ex;
        }
    }

    @Override
    @Transactional
    public void deactivateGenre(Long genreId) {
        Genre genre = genreRepository.findById(genreId)
                .orElseThrow(() -> new GenreNotFoundException(genreId));

        if (genre.getGenreStatus() != GenreStatus.INACTIVE) {
            genre.setGenreStatus(GenreStatus.INACTIVE);
            genreRepository.saveAndFlush(genre);
            log.info("Deactivated genre id: {}", genreId);
        } else {
            log.info("Genre id: {} is already INACTIVE, no-op", genreId);
        }
    }

    @Override
    @Transactional
    public GenreResponse reactivateGenre(Long genreId) {
        Genre genre = genreRepository.findById(genreId)
                .orElseThrow(() -> new GenreNotFoundException(genreId));

        if (genre.getGenreStatus() != GenreStatus.ACTIVE) {
            genre.setGenreStatus(GenreStatus.ACTIVE);
            genre = genreRepository.saveAndFlush(genre);
            log.info("Reactivated genre id: {}", genreId);
        } else {
            log.info("Genre id: {} is already ACTIVE, returning current entity", genreId);
        }
        return genreMapper.toResponse(genre);
    }

    @Override
    @Transactional
    public void deleteGenre(Long genreId) {
        Genre genre = genreRepository.findById(genreId)
                .orElseThrow(() -> new GenreNotFoundException(genreId));

        if (movieRepository.existsByGenresGenreId(genreId)) {
            throw new GenreDependencyConflictException(genreId);
        }

        try {
            genreRepository.delete(genre);
            genreRepository.flush();
            log.info("Deleted genre id: {}", genreId);
        } catch (DataIntegrityViolationException ex) {
            if (DatabaseConstraintUtils.isConstraintViolation(ex, "fk_movie_genre_genre", "movie_genre")) {
                throw new GenreDependencyConflictException(genreId);
            }
            throw ex;
        }
    }
}
