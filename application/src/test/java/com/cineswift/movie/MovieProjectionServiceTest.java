package com.cineswift.movie;

import com.cineswift.common.exception.ConflictException;
import com.cineswift.movie.api.dto.AddProjectionToMovieRequest;
import com.cineswift.movie.api.dto.ProjectionResponse;
import com.cineswift.movie.api.exception.DuplicateMovieProjectionException;
import com.cineswift.movie.api.exception.MovieNotFoundException;
import com.cineswift.movie.api.exception.MovieProjectionNotFoundException;
import com.cineswift.movie.api.exception.ProjectionDependencyConflictException;
import com.cineswift.movie.api.exception.ProjectionNotFoundException;
import com.cineswift.movie.api.model.ProjectionStatus;
import com.cineswift.movie.internal.mapper.ProjectionMapper;
import com.cineswift.movie.internal.model.Movie;
import com.cineswift.movie.internal.model.MovieProjection;
import com.cineswift.movie.internal.model.MovieProjectionId;
import com.cineswift.movie.internal.model.Projection;
import com.cineswift.movie.internal.repository.MovieProjectionRepository;
import com.cineswift.movie.internal.repository.MovieRepository;
import com.cineswift.movie.internal.repository.ProjectionRepository;
import com.cineswift.movie.internal.service.MovieProjectionServiceImpl;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MovieProjectionServiceTest {

    @Mock
    private MovieRepository movieRepository;

    @Mock
    private ProjectionRepository projectionRepository;

    @Mock
    private MovieProjectionRepository movieProjectionRepository;

    @Mock
    private ProjectionMapper projectionMapper;

    @InjectMocks
    private MovieProjectionServiceImpl movieProjectionService;

    @Test
    @DisplayName("addProjectionToMovie associates projection with movie successfully")
    void addProjectionToMovieSuccess() {
        Movie movie = Movie.builder().movieId(10L).movieTitle("Inception").build();
        Projection projection = Projection.builder().projectionId(2L).projectionName("IMAX").projectionStatus(ProjectionStatus.ACTIVE).build();
        AddProjectionToMovieRequest req = AddProjectionToMovieRequest.builder().projectionId(2L).build();
        ProjectionResponse res = ProjectionResponse.builder().projectionId(2L).projectionName("IMAX").projectionStatus(ProjectionStatus.ACTIVE).build();

        when(movieRepository.findById(10L)).thenReturn(Optional.of(movie));
        when(projectionRepository.findByIdForShare(2L)).thenReturn(Optional.of(projection));
        when(movieProjectionRepository.existsByIdMovieIdAndIdProjectionId(10L, 2L)).thenReturn(false);
        when(projectionMapper.toResponse(projection)).thenReturn(res);

        ProjectionResponse actual = movieProjectionService.addProjectionToMovie(10L, req);

        assertThat(actual.getProjectionId()).isEqualTo(2L);
        verify(movieProjectionRepository).save(any(MovieProjection.class));
    }

    @Test
    @DisplayName("addProjectionToMovie throws ConflictException when projection is INACTIVE")
    void addProjectionInactiveThrowsConflict() {
        Movie movie = Movie.builder().movieId(10L).movieTitle("Inception").build();
        Projection projection = Projection.builder().projectionId(2L).projectionName("IMAX").projectionStatus(ProjectionStatus.INACTIVE).build();
        AddProjectionToMovieRequest req = AddProjectionToMovieRequest.builder().projectionId(2L).build();

        when(movieRepository.findById(10L)).thenReturn(Optional.of(movie));
        when(projectionRepository.findByIdForShare(2L)).thenReturn(Optional.of(projection));

        assertThatThrownBy(() -> movieProjectionService.addProjectionToMovie(10L, req))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Cannot associate inactive projection format: IMAX");
    }

    @Test
    @DisplayName("addProjectionToMovie throws DuplicateMovieProjectionException when association already exists")
    void addProjectionDuplicateThrows() {
        Movie movie = Movie.builder().movieId(10L).build();
        Projection projection = Projection.builder().projectionId(2L).projectionStatus(ProjectionStatus.ACTIVE).build();
        AddProjectionToMovieRequest req = AddProjectionToMovieRequest.builder().projectionId(2L).build();

        when(movieRepository.findById(10L)).thenReturn(Optional.of(movie));
        when(projectionRepository.findByIdForShare(2L)).thenReturn(Optional.of(projection));
        when(movieProjectionRepository.existsByIdMovieIdAndIdProjectionId(10L, 2L)).thenReturn(true);

        assertThatThrownBy(() -> movieProjectionService.addProjectionToMovie(10L, req))
                .isInstanceOf(DuplicateMovieProjectionException.class);
    }

    @Test
    @DisplayName("addProjectionToMovie translates movie_projection_pkey DataIntegrityViolationException to DuplicateMovieProjectionException")
    void addProjectionTranslatesPrimaryKeyViolation() {
        Movie movie = Movie.builder().movieId(10L).build();
        Projection projection = Projection.builder().projectionId(2L).projectionStatus(ProjectionStatus.ACTIVE).build();
        AddProjectionToMovieRequest req = AddProjectionToMovieRequest.builder().projectionId(2L).build();

        when(movieRepository.findById(10L)).thenReturn(Optional.of(movie));
        when(projectionRepository.findByIdForShare(2L)).thenReturn(Optional.of(projection));
        when(movieProjectionRepository.existsByIdMovieIdAndIdProjectionId(10L, 2L)).thenReturn(false);

        SQLException sqlEx = new SQLException("movie_projection_pkey", "23505");
        ConstraintViolationException cve = new ConstraintViolationException("PK error", sqlEx, "movie_projection_pkey");
        DataIntegrityViolationException dive = new DataIntegrityViolationException("Conflict", cve);

        doThrow(dive).when(movieProjectionRepository).flush();

        assertThatThrownBy(() -> movieProjectionService.addProjectionToMovie(10L, req))
                .isInstanceOf(DuplicateMovieProjectionException.class);
    }

    @Test
    @DisplayName("getProjectionsForMovie filters INACTIVE projections for non-admin")
    void getProjectionsForMovieNonAdminActiveOnly() {
        when(movieRepository.existsById(10L)).thenReturn(true);

        Projection p1 = Projection.builder().projectionId(1L).projectionName("IMAX").projectionStatus(ProjectionStatus.ACTIVE).build();
        Projection p2 = Projection.builder().projectionId(2L).projectionName("4DX").projectionStatus(ProjectionStatus.INACTIVE).build();
        MovieProjection mp1 = MovieProjection.builder().id(new MovieProjectionId(10L, 1L)).projection(p1).build();
        MovieProjection mp2 = MovieProjection.builder().id(new MovieProjectionId(10L, 2L)).projection(p2).build();

        when(movieProjectionRepository.findByMovieIdOrdered(10L)).thenReturn(List.of(mp1, mp2));
        when(projectionMapper.toResponseList(List.of(p1))).thenReturn(List.of(ProjectionResponse.builder().projectionId(1L).projectionStatus(ProjectionStatus.ACTIVE).build()));

        List<ProjectionResponse> responses = movieProjectionService.getProjectionsForMovie(10L, false);

        assertThat(responses).hasSize(1);
        assertThat(responses.get(0).getProjectionId()).isEqualTo(1L);
    }

    @Test
    @DisplayName("getProjectionsForMovie returns all projections for admin")
    void getProjectionsForMovieAdminAll() {
        when(movieRepository.existsById(10L)).thenReturn(true);

        Projection p1 = Projection.builder().projectionId(1L).projectionName("IMAX").projectionStatus(ProjectionStatus.ACTIVE).build();
        Projection p2 = Projection.builder().projectionId(2L).projectionName("4DX").projectionStatus(ProjectionStatus.INACTIVE).build();
        MovieProjection mp1 = MovieProjection.builder().id(new MovieProjectionId(10L, 1L)).projection(p1).build();
        MovieProjection mp2 = MovieProjection.builder().id(new MovieProjectionId(10L, 2L)).projection(p2).build();

        when(movieProjectionRepository.findByMovieIdOrdered(10L)).thenReturn(List.of(mp1, mp2));
        when(projectionMapper.toResponseList(List.of(p1, p2))).thenReturn(List.of(
                ProjectionResponse.builder().projectionId(1L).projectionStatus(ProjectionStatus.ACTIVE).build(),
                ProjectionResponse.builder().projectionId(2L).projectionStatus(ProjectionStatus.INACTIVE).build()
        ));

        List<ProjectionResponse> responses = movieProjectionService.getProjectionsForMovie(10L, true);

        assertThat(responses).hasSize(2);
    }

    @Test
    @DisplayName("removeProjectionFromMovie translates fk_shows_movie_projection to ProjectionDependencyConflictException")
    void removeProjectionTranslatesFkShowsMovieProjection() {
        when(movieRepository.existsById(10L)).thenReturn(true);
        when(projectionRepository.existsById(2L)).thenReturn(true);
        when(movieProjectionRepository.existsByIdMovieIdAndIdProjectionId(10L, 2L)).thenReturn(true);

        SQLException sqlEx = new SQLException("fk_shows_movie_projection", "23503");
        ConstraintViolationException cve = new ConstraintViolationException("FK error", sqlEx, "fk_shows_movie_projection");
        DataIntegrityViolationException dive = new DataIntegrityViolationException("Constraint violation", cve);

        doThrow(dive).when(movieProjectionRepository).flush();

        assertThatThrownBy(() -> movieProjectionService.removeProjectionFromMovie(10L, 2L))
                .isInstanceOf(ProjectionDependencyConflictException.class)
                .hasMessageContaining("existing shows reference it");
    }

    @Test
    @DisplayName("isProjectionSupportedByMovie returns correct boolean")
    void isProjectionSupported() {
        when(movieProjectionRepository.existsByIdMovieIdAndIdProjectionId(10L, 2L)).thenReturn(true);
        when(movieProjectionRepository.existsByIdMovieIdAndIdProjectionId(10L, 3L)).thenReturn(false);

        assertThat(movieProjectionService.isProjectionSupportedByMovie(10L, 2L)).isTrue();
        assertThat(movieProjectionService.isProjectionSupportedByMovie(10L, 3L)).isFalse();
        assertThat(movieProjectionService.isProjectionSupportedByMovie(null, 2L)).isFalse();
    }
}
