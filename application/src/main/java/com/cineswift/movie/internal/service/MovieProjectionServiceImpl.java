package com.cineswift.movie.internal.service;

import com.cineswift.common.exception.ConflictException;
import com.cineswift.common.util.DatabaseConstraintUtils;
import com.cineswift.movie.api.dto.AddProjectionToMovieRequest;
import com.cineswift.movie.api.dto.ProjectionResponse;
import com.cineswift.movie.api.exception.DuplicateMovieProjectionException;
import com.cineswift.movie.api.exception.MovieNotFoundException;
import com.cineswift.movie.api.exception.MovieProjectionNotFoundException;
import com.cineswift.movie.api.exception.ProjectionDependencyConflictException;
import com.cineswift.movie.api.exception.ProjectionNotFoundException;
import com.cineswift.movie.api.model.ProjectionStatus;
import com.cineswift.movie.api.service.MovieProjectionService;
import com.cineswift.movie.internal.mapper.ProjectionMapper;
import com.cineswift.movie.internal.model.Movie;
import com.cineswift.movie.internal.model.MovieProjection;
import com.cineswift.movie.internal.model.MovieProjectionId;
import com.cineswift.movie.internal.model.Projection;
import com.cineswift.movie.internal.repository.MovieProjectionRepository;
import com.cineswift.movie.internal.repository.MovieRepository;
import com.cineswift.movie.internal.repository.ProjectionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class MovieProjectionServiceImpl implements MovieProjectionService {

    private final MovieRepository movieRepository;
    private final ProjectionRepository projectionRepository;
    private final MovieProjectionRepository movieProjectionRepository;
    private final ProjectionMapper projectionMapper;

    @Override
    @Transactional
    public ProjectionResponse addProjectionToMovie(Long movieId, AddProjectionToMovieRequest request) {
        Movie movie = movieRepository.findById(movieId)
                .orElseThrow(() -> new MovieNotFoundException(movieId));

        Projection projection = projectionRepository.findByIdForShare(request.getProjectionId())
                .orElseThrow(() -> new ProjectionNotFoundException(request.getProjectionId()));

        if (projection.getProjectionStatus() == ProjectionStatus.INACTIVE) {
            throw new ConflictException("Cannot associate inactive projection format: " + projection.getProjectionName());
        }

        if (movieProjectionRepository.existsByIdMovieIdAndIdProjectionId(movieId, request.getProjectionId())) {
            throw new DuplicateMovieProjectionException(movieId, request.getProjectionId());
        }

        MovieProjection movieProjection = MovieProjection.builder()
                .id(new MovieProjectionId(movieId, request.getProjectionId()))
                .movie(movie)
                .projection(projection)
                .build();

        try {
            movieProjectionRepository.save(movieProjection);
            movieProjectionRepository.flush();
            log.info("Associated projection format {} with movie {}", request.getProjectionId(), movieId);
            return projectionMapper.toResponse(projection);
        } catch (DataIntegrityViolationException ex) {
            if (DatabaseConstraintUtils.isConstraintViolation(ex, "movie_projection_pkey")) {
                log.warn("Database primary key violation on movie_projection: movieId={}, projectionId={}", movieId, request.getProjectionId());
                throw new DuplicateMovieProjectionException(movieId, request.getProjectionId());
            }
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProjectionResponse> getProjectionsForMovie(Long movieId) {
        return getProjectionsForMovie(movieId, true);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProjectionResponse> getProjectionsForMovie(Long movieId, boolean isAdmin) {
        if (!movieRepository.existsById(movieId)) {
            throw new MovieNotFoundException(movieId);
        }

        List<MovieProjection> associations = movieProjectionRepository.findByMovieIdOrdered(movieId);
        List<Projection> projections = associations.stream()
                .map(MovieProjection::getProjection)
                .filter(p -> isAdmin || p.getProjectionStatus() == ProjectionStatus.ACTIVE)
                .toList();

        return projectionMapper.toResponseList(projections);
    }

    @Override
    @Transactional
    public void removeProjectionFromMovie(Long movieId, Long projectionId) {
        if (!movieRepository.existsById(movieId)) {
            throw new MovieNotFoundException(movieId);
        }

        if (!projectionRepository.existsById(projectionId)) {
            throw new ProjectionNotFoundException(projectionId);
        }

        if (!movieProjectionRepository.existsByIdMovieIdAndIdProjectionId(movieId, projectionId)) {
            throw new MovieProjectionNotFoundException(movieId, projectionId);
        }

        try {
            movieProjectionRepository.deleteByIdMovieIdAndIdProjectionId(movieId, projectionId);
            movieProjectionRepository.flush();
            log.info("Disassociated projection format {} from movie {}", projectionId, movieId);
        } catch (DataIntegrityViolationException ex) {
            if (DatabaseConstraintUtils.isConstraintViolation(ex, "fk_shows_movie_projection")) {
                log.warn("Cannot remove projection format {} from movie {} due to database foreign key constraints", projectionId, movieId);
                throw new ProjectionDependencyConflictException("Cannot remove projection from movie because existing shows reference it", ex);
            }
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isProjectionSupportedByMovie(Long movieId, Long projectionId) {
        if (movieId == null || projectionId == null) {
            return false;
        }
        return movieProjectionRepository.existsByIdMovieIdAndIdProjectionId(movieId, projectionId);
    }
}
