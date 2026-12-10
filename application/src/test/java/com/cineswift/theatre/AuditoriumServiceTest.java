package com.cineswift.theatre;

import com.cineswift.common.exception.ConflictException;
import com.cineswift.theatre.api.dto.AuditoriumResponse;
import com.cineswift.theatre.api.dto.CreateAuditoriumRequest;
import com.cineswift.theatre.api.dto.UpdateAuditoriumRequest;
import com.cineswift.theatre.api.exception.AuditoriumDependencyConflictException;
import com.cineswift.theatre.api.exception.AuditoriumNotFoundException;
import com.cineswift.theatre.api.exception.DuplicateResourceException;
import com.cineswift.theatre.api.exception.TheatreAccessDeniedException;
import com.cineswift.theatre.api.exception.TheatreNotFoundException;
import com.cineswift.theatre.api.model.TheatreStatus;
import com.cineswift.user.api.dto.UserResponse;
import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
import com.cineswift.user.api.service.UserService;
import com.cineswift.theatre.internal.mapper.AuditoriumMapper;
import com.cineswift.theatre.internal.model.Auditorium;
import com.cineswift.theatre.internal.model.Theatre;
import com.cineswift.theatre.internal.repository.AuditoriumRepository;
import com.cineswift.theatre.internal.repository.SeatRepository;
import com.cineswift.theatre.internal.repository.SectionRepository;
import com.cineswift.theatre.internal.repository.TheatreRepository;
import com.cineswift.theatre.internal.service.AuditoriumServiceImpl;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.sql.SQLException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuditoriumServiceTest {

    @Mock
    private AuditoriumRepository auditoriumRepository;

    @Mock
    private TheatreRepository theatreRepository;

    @Mock
    private SectionRepository sectionRepository;

    @Mock
    private SeatRepository seatRepository;

    @Mock
    private UserService userService;

    @Mock
    private AuditoriumMapper auditoriumMapper;

    @InjectMocks
    private AuditoriumServiceImpl auditoriumService;

    @Test
    @DisplayName("createAuditorium succeeds for theatre owner")
    void createAuditoriumSuccess() {
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(5L).theatreStatus(TheatreStatus.ACTIVE).build();
        CreateAuditoriumRequest req = new CreateAuditoriumRequest("Screen 1", 10, 15);

        Auditorium saved = Auditorium.builder().auditoriumId(20L).theatre(theatre).auditoriumName("Screen 1").build();
        AuditoriumResponse res = AuditoriumResponse.builder().auditoriumId(20L).auditoriumName("Screen 1").build();

        when(theatreRepository.findById(10L)).thenReturn(Optional.of(theatre));
        when(userService.lockUserForShare(5L)).thenReturn(UserResponse.builder()
                .userId(5L)
                .role(UserRole.HOST)
                .accountStatus(UserAccountStatus.ACTIVE)
                .build());
        when(auditoriumRepository.existsByTheatreTheatreIdAndAuditoriumName(10L, "Screen 1")).thenReturn(false);
        when(auditoriumRepository.save(any(Auditorium.class))).thenReturn(saved);
        when(auditoriumMapper.toResponse(saved)).thenReturn(res);

        AuditoriumResponse actual = auditoriumService.createAuditorium(10L, req, 5L, false);

        assertThat(actual.getAuditoriumId()).isEqualTo(20L);
    }

    @Test
    @DisplayName("createAuditorium throws DuplicateResourceException when name exists in theatre")
    void createAuditoriumDuplicateName() {
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(5L).theatreStatus(TheatreStatus.ACTIVE).build();
        CreateAuditoriumRequest req = new CreateAuditoriumRequest("Screen 1", 10, 15);

        when(theatreRepository.findById(10L)).thenReturn(Optional.of(theatre));
        when(userService.lockUserForShare(5L)).thenReturn(UserResponse.builder()
                .userId(5L)
                .role(UserRole.HOST)
                .accountStatus(UserAccountStatus.ACTIVE)
                .build());
        when(auditoriumRepository.existsByTheatreTheatreIdAndAuditoriumName(10L, "Screen 1")).thenReturn(true);

        assertThatThrownBy(() -> auditoriumService.createAuditorium(10L, req, 5L, false))
                .isInstanceOf(DuplicateResourceException.class);
    }

    @Test
    @DisplayName("updateAuditorium throws ConflictException when shrinking rows below existing seats")
    void updateAuditoriumShrinkRowsConflict() {
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(5L).build();
        Auditorium aud = Auditorium.builder().auditoriumId(20L).theatre(theatre).auditoriumName("Screen 1").rows(10).columns(15).build();

        UpdateAuditoriumRequest req = new UpdateAuditoriumRequest("Screen 1", 5, 15);

        when(auditoriumRepository.findById(20L)).thenReturn(Optional.of(aud));
        when(seatRepository.existsBySectionAuditoriumAuditoriumIdAndGridRowGreaterThanEqual(20L, 5)).thenReturn(true);

        assertThatThrownBy(() -> auditoriumService.updateAuditorium(20L, req, 5L, false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("existing seats exceed new boundaries");
    }

    @Test
    @DisplayName("updateAuditorium throws ConflictException when shrinking columns below existing seats")
    void updateAuditoriumShrinkColsConflict() {
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(5L).build();
        Auditorium aud = Auditorium.builder().auditoriumId(20L).theatre(theatre).auditoriumName("Screen 1").rows(10).columns(15).build();

        UpdateAuditoriumRequest req = new UpdateAuditoriumRequest("Screen 1", 10, 8);

        when(auditoriumRepository.findById(20L)).thenReturn(Optional.of(aud));
        when(seatRepository.existsBySectionAuditoriumAuditoriumIdAndGridRowGreaterThanEqual(20L, 10)).thenReturn(false);
        when(seatRepository.existsBySectionAuditoriumAuditoriumIdAndGridColGreaterThanEqual(20L, 8)).thenReturn(true);

        assertThatThrownBy(() -> auditoriumService.updateAuditorium(20L, req, 5L, false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("existing seats exceed new boundaries");
    }

    @Test
    @DisplayName("deleteAuditorium soft-deletes auditorium and cascades DELETED to sections and seats")
    void deleteAuditoriumSoftDeletesAndCascades() {
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(5L).build();
        Auditorium aud = Auditorium.builder().auditoriumId(20L).theatre(theatre).auditoriumStatus(com.cineswift.theatre.api.model.AuditoriumStatus.ACTIVE).build();
        com.cineswift.theatre.internal.model.Section sec = com.cineswift.theatre.internal.model.Section.builder().sectionId(30L).auditorium(aud).sectionStatus(com.cineswift.theatre.api.model.SectionStatus.ACTIVE).build();
        com.cineswift.theatre.internal.model.Seat seat = com.cineswift.theatre.internal.model.Seat.builder().seatId(40L).section(sec).seatStatus(com.cineswift.theatre.api.model.SeatStatus.ACTIVE).build();

        when(auditoriumRepository.findById(20L)).thenReturn(Optional.of(aud));
        when(sectionRepository.findByAuditoriumAuditoriumIdOrderBySectionIdAscForUpdate(20L)).thenReturn(java.util.List.of(sec));
        when(seatRepository.findBySectionAuditoriumAuditoriumIdOrderBySeatIdAscForUpdate(20L)).thenReturn(java.util.List.of(seat));

        auditoriumService.deleteAuditorium(20L, 5L, false);

        assertThat(aud.getAuditoriumStatus()).isEqualTo(com.cineswift.theatre.api.model.AuditoriumStatus.DELETED);
        assertThat(sec.getSectionStatus()).isEqualTo(com.cineswift.theatre.api.model.SectionStatus.DELETED);
        assertThat(seat.getSeatStatus()).isEqualTo(com.cineswift.theatre.api.model.SeatStatus.DELETED);
        verify(auditoriumRepository).save(aud);
        verify(sectionRepository).saveAll(java.util.List.of(sec));
        verify(seatRepository).saveAll(java.util.List.of(seat));
    }

    @Test
    @DisplayName("deleteAuditorium throws AuditoriumNotFoundException when already DELETED for non-admin")
    void deleteAuditoriumAlreadyDeletedThrowsNotFound() {
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(5L).build();
        Auditorium aud = Auditorium.builder().auditoriumId(20L).theatre(theatre).auditoriumStatus(com.cineswift.theatre.api.model.AuditoriumStatus.DELETED).build();

        when(auditoriumRepository.findById(20L)).thenReturn(Optional.of(aud));

        assertThatThrownBy(() -> auditoriumService.deleteAuditorium(20L, 5L, false))
                .isInstanceOf(AuditoriumNotFoundException.class);
    }

    @Test
    @DisplayName("createAuditorium throws TheatreNotFoundException when parent theatre does not exist")
    void createAuditoriumParentTheatreNotFoundThrows() {
        CreateAuditoriumRequest req = new CreateAuditoriumRequest("Screen 1", 10, 15);
        when(theatreRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> auditoriumService.createAuditorium(999L, req, 5L, false))
                .isInstanceOf(TheatreNotFoundException.class);
    }
}
