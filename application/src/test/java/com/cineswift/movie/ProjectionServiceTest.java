package com.cineswift.movie;

import com.cineswift.movie.api.dto.CreateProjectionRequest;
import com.cineswift.movie.api.dto.ProjectionResponse;
import com.cineswift.movie.api.dto.UpdateProjectionRequest;
import com.cineswift.movie.api.exception.DuplicateProjectionException;
import com.cineswift.movie.api.exception.ProjectionDependencyConflictException;
import com.cineswift.movie.api.exception.ProjectionNotFoundException;
import com.cineswift.movie.api.model.ProjectionStatus;
import com.cineswift.movie.api.spi.ProjectionDeactivationGuard;
import com.cineswift.movie.internal.mapper.ProjectionMapper;
import com.cineswift.movie.internal.model.Projection;
import com.cineswift.movie.internal.repository.MovieProjectionRepository;
import com.cineswift.movie.internal.repository.ProjectionRepository;
import com.cineswift.movie.internal.service.ProjectionServiceImpl;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProjectionServiceTest {

    @Mock
    private ProjectionRepository projectionRepository;

    @Mock
    private MovieProjectionRepository movieProjectionRepository;

    @Mock
    private ProjectionMapper projectionMapper;

    @Mock
    private ProjectionDeactivationGuard projectionDeactivationGuard;

    @InjectMocks
    private ProjectionServiceImpl projectionService;

    @Test
    @DisplayName("createProjection normalizes name to uppercase and saves with ACTIVE status")
    void createProjectionNormalizesName() {
        CreateProjectionRequest req = CreateProjectionRequest.builder().projectionName("  imax 3d  ").build();
        Projection saved = Projection.builder().projectionId(1L).projectionName("IMAX 3D").projectionStatus(ProjectionStatus.ACTIVE).build();
        ProjectionResponse res = ProjectionResponse.builder().projectionId(1L).projectionName("IMAX 3D").projectionStatus(ProjectionStatus.ACTIVE).build();

        when(projectionRepository.existsByNormalizedName("IMAX 3D")).thenReturn(false);
        when(projectionRepository.save(any(Projection.class))).thenReturn(saved);
        when(projectionMapper.toResponse(saved)).thenReturn(res);

        ProjectionResponse actual = projectionService.createProjection(req);

        assertThat(actual.getProjectionName()).isEqualTo("IMAX 3D");
        assertThat(actual.getProjectionStatus()).isEqualTo(ProjectionStatus.ACTIVE);
        verify(projectionRepository).save(any(Projection.class));
    }

    @Test
    @DisplayName("createProjection throws DuplicateProjectionException when normalized name exists")
    void createProjectionDuplicateThrows() {
        CreateProjectionRequest req = CreateProjectionRequest.builder().projectionName("IMAX").build();
        when(projectionRepository.existsByNormalizedName("IMAX")).thenReturn(true);

        assertThatThrownBy(() -> projectionService.createProjection(req))
                .isInstanceOf(DuplicateProjectionException.class);
    }

    @Test
    @DisplayName("createProjection throws IllegalArgumentException when name exceeds 100 characters")
    void createProjectionNameTooLongThrows() {
        CreateProjectionRequest req = CreateProjectionRequest.builder().projectionName("A".repeat(101)).build();

        assertThatThrownBy(() -> projectionService.createProjection(req))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cannot exceed 100 characters");
    }

    @Test
    @DisplayName("createProjection throws IllegalArgumentException when name is blank")
    void createProjectionBlankThrows() {
        CreateProjectionRequest req = CreateProjectionRequest.builder().projectionName("   ").build();

        assertThatThrownBy(() -> projectionService.createProjection(req))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cannot be blank");
    }

    @Test
    @DisplayName("createProjection translates uk_projections_normalized_name DataIntegrityViolationException to DuplicateProjectionException")
    void createProjectionTranslatesConstraintViolation() {
        CreateProjectionRequest req = CreateProjectionRequest.builder().projectionName("4DX").build();
        when(projectionRepository.existsByNormalizedName("4DX")).thenReturn(false);
        when(projectionRepository.save(any(Projection.class))).thenReturn(Projection.builder().projectionName("4DX").build());

        SQLException sqlEx = new SQLException("uk_projections_normalized_name", "23505");
        ConstraintViolationException cve = new ConstraintViolationException("Unique error", sqlEx, "uk_projections_normalized_name");
        DataIntegrityViolationException dive = new DataIntegrityViolationException("Conflict", cve);

        doThrow(dive).when(projectionRepository).flush();

        assertThatThrownBy(() -> projectionService.createProjection(req))
                .isInstanceOf(DuplicateProjectionException.class);
    }

    @Test
    @DisplayName("getProjectionById throws ProjectionNotFoundException when missing")
    void getProjectionByIdNotFound() {
        when(projectionRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> projectionService.getProjectionById(99L))
                .isInstanceOf(ProjectionNotFoundException.class);
    }

    @Test
    @DisplayName("getProjectionById hides INACTIVE projection from non-admin")
    void getProjectionByIdNonAdminInactiveHidden() {
        Projection inactive = Projection.builder().projectionId(1L).projectionName("IMAX").projectionStatus(ProjectionStatus.INACTIVE).build();
        when(projectionRepository.findById(1L)).thenReturn(Optional.of(inactive));

        assertThatThrownBy(() -> projectionService.getProjectionById(1L, false))
                .isInstanceOf(ProjectionNotFoundException.class);
    }

    @Test
    @DisplayName("getProjectionById returns INACTIVE projection to admin")
    void getProjectionByIdAdminInactiveVisible() {
        Projection inactive = Projection.builder().projectionId(1L).projectionName("IMAX").projectionStatus(ProjectionStatus.INACTIVE).build();
        ProjectionResponse res = ProjectionResponse.builder().projectionId(1L).projectionName("IMAX").projectionStatus(ProjectionStatus.INACTIVE).build();
        when(projectionRepository.findById(1L)).thenReturn(Optional.of(inactive));
        when(projectionMapper.toResponse(inactive)).thenReturn(res);

        ProjectionResponse actual = projectionService.getProjectionById(1L, true);

        assertThat(actual.getProjectionStatus()).isEqualTo(ProjectionStatus.INACTIVE);
    }

    @Test
    @DisplayName("getAllProjections returns only ACTIVE projections for non-admin")
    void getAllProjectionsNonAdminActiveOnly() {
        Projection p1 = Projection.builder().projectionId(1L).projectionName("IMAX").projectionStatus(ProjectionStatus.ACTIVE).build();
        ProjectionResponse r1 = ProjectionResponse.builder().projectionId(1L).projectionName("IMAX").projectionStatus(ProjectionStatus.ACTIVE).build();
        when(projectionRepository.findByProjectionStatusOrdered(ProjectionStatus.ACTIVE)).thenReturn(List.of(p1));
        when(projectionMapper.toResponseList(List.of(p1))).thenReturn(List.of(r1));

        List<ProjectionResponse> list = projectionService.getAllProjections(false);

        assertThat(list).hasSize(1);
        assertThat(list.get(0).getProjectionStatus()).isEqualTo(ProjectionStatus.ACTIVE);
    }

    @Test
    @DisplayName("getAllProjections returns all projections for admin")
    void getAllProjectionsAdminAll() {
        Projection p1 = Projection.builder().projectionId(1L).projectionName("IMAX").projectionStatus(ProjectionStatus.ACTIVE).build();
        Projection p2 = Projection.builder().projectionId(2L).projectionName("4DX").projectionStatus(ProjectionStatus.INACTIVE).build();
        ProjectionResponse r1 = ProjectionResponse.builder().projectionId(1L).projectionName("IMAX").projectionStatus(ProjectionStatus.ACTIVE).build();
        ProjectionResponse r2 = ProjectionResponse.builder().projectionId(2L).projectionName("4DX").projectionStatus(ProjectionStatus.INACTIVE).build();
        when(projectionRepository.findAllOrdered()).thenReturn(List.of(p1, p2));
        when(projectionMapper.toResponseList(List.of(p1, p2))).thenReturn(List.of(r1, r2));

        List<ProjectionResponse> list = projectionService.getAllProjections(true);

        assertThat(list).hasSize(2);
    }

    @Test
    @DisplayName("deactivateProjection acquires pessimistic write lock, calls guard, and sets INACTIVE")
    void deactivateProjectionSuccess() {
        Projection p = Projection.builder().projectionId(1L).projectionName("IMAX").projectionStatus(ProjectionStatus.ACTIVE).build();
        when(projectionRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(p));

        projectionService.deactivateProjection(1L);

        assertThat(p.getProjectionStatus()).isEqualTo(ProjectionStatus.INACTIVE);
        verify(projectionDeactivationGuard).validateCanDeactivateProjection(1L);
        verify(projectionRepository).save(p);
        verify(projectionRepository).flush();
    }

    @Test
    @DisplayName("deactivateProjection is idempotent when already INACTIVE")
    void deactivateProjectionIdempotent() {
        Projection p = Projection.builder().projectionId(1L).projectionName("IMAX").projectionStatus(ProjectionStatus.INACTIVE).build();
        when(projectionRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(p));

        projectionService.deactivateProjection(1L);

        verify(projectionDeactivationGuard, never()).validateCanDeactivateProjection(any());
        verify(projectionRepository, never()).save(any());
    }

    @Test
    @DisplayName("reactivateProjection sets status to ACTIVE")
    void reactivateProjectionSuccess() {
        Projection p = Projection.builder().projectionId(1L).projectionName("IMAX").projectionStatus(ProjectionStatus.INACTIVE).build();
        Projection updated = Projection.builder().projectionId(1L).projectionName("IMAX").projectionStatus(ProjectionStatus.ACTIVE).build();
        ProjectionResponse res = ProjectionResponse.builder().projectionId(1L).projectionName("IMAX").projectionStatus(ProjectionStatus.ACTIVE).build();
        when(projectionRepository.findById(1L)).thenReturn(Optional.of(p));
        when(projectionRepository.save(p)).thenReturn(updated);
        when(projectionMapper.toResponse(updated)).thenReturn(res);

        ProjectionResponse actual = projectionService.reactivateProjection(1L);

        assertThat(actual.getProjectionStatus()).isEqualTo(ProjectionStatus.ACTIVE);
        verify(projectionRepository).save(p);
    }

    @Test
    @DisplayName("deleteProjection throws ProjectionDependencyConflictException when movie projections exist")
    void deleteProjectionWithAssociationsThrows() {
        Projection proj = Projection.builder().projectionId(1L).projectionName("IMAX").build();
        when(projectionRepository.findById(1L)).thenReturn(Optional.of(proj));
        when(movieProjectionRepository.existsByIdProjectionId(1L)).thenReturn(true);

        assertThatThrownBy(() -> projectionService.deleteProjection(1L))
                .isInstanceOf(ProjectionDependencyConflictException.class)
                .hasMessageContaining("existing records reference it");
    }

    @Test
    @DisplayName("deleteProjection translates fk_shows_projection DataIntegrityViolationException to ProjectionDependencyConflictException")
    void deleteProjectionTranslatesFkShowsProjection() {
        Projection proj = Projection.builder().projectionId(1L).projectionName("IMAX").build();
        when(projectionRepository.findById(1L)).thenReturn(Optional.of(proj));
        when(movieProjectionRepository.existsByIdProjectionId(1L)).thenReturn(false);

        SQLException sqlEx = new SQLException("fk_shows_projection", "23503");
        ConstraintViolationException cve = new ConstraintViolationException("FK error", sqlEx, "fk_shows_projection");
        DataIntegrityViolationException dive = new DataIntegrityViolationException("Constraint violation", cve);

        doThrow(dive).when(projectionRepository).flush();

        assertThatThrownBy(() -> projectionService.deleteProjection(1L))
                .isInstanceOf(ProjectionDependencyConflictException.class);
    }

    @Test
    @DisplayName("isProjectionActive returns true when ACTIVE, false when INACTIVE or missing")
    void isProjectionActiveTest() {
        Projection active = Projection.builder().projectionId(1L).projectionStatus(ProjectionStatus.ACTIVE).build();
        Projection inactive = Projection.builder().projectionId(2L).projectionStatus(ProjectionStatus.INACTIVE).build();
        when(projectionRepository.findById(1L)).thenReturn(Optional.of(active));
        when(projectionRepository.findById(2L)).thenReturn(Optional.of(inactive));
        when(projectionRepository.findById(99L)).thenReturn(Optional.empty());

        assertThat(projectionService.isProjectionActive(1L)).isTrue();
        assertThat(projectionService.isProjectionActive(2L)).isFalse();
        assertThat(projectionService.isProjectionActive(99L)).isFalse();
        assertThat(projectionService.isProjectionActive(null)).isFalse();
    }

    @Test
    @DisplayName("lockProjectionForShare acquires pessimistic read lock and returns response")
    void lockProjectionForShareSuccess() {
        Projection p = Projection.builder().projectionId(1L).projectionName("IMAX").projectionStatus(ProjectionStatus.ACTIVE).build();
        ProjectionResponse res = ProjectionResponse.builder().projectionId(1L).projectionName("IMAX").projectionStatus(ProjectionStatus.ACTIVE).build();
        when(projectionRepository.findByIdForShare(1L)).thenReturn(Optional.of(p));
        when(projectionMapper.toResponse(p)).thenReturn(res);

        ProjectionResponse actual = projectionService.lockProjectionForShare(1L);

        assertThat(actual.getProjectionId()).isEqualTo(1L);
        verify(projectionRepository).findByIdForShare(1L);
    }
}
