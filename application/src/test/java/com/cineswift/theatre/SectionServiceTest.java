package com.cineswift.theatre;

import com.cineswift.common.exception.ConflictException;
import com.cineswift.theatre.api.dto.CreateSectionRequest;
import com.cineswift.theatre.api.dto.SectionResponse;
import com.cineswift.theatre.api.dto.UpdateSectionRequest;
import com.cineswift.theatre.api.exception.AuditoriumNotFoundException;
import com.cineswift.theatre.api.exception.DuplicateResourceException;
import com.cineswift.theatre.api.exception.SectionNotFoundException;
import com.cineswift.theatre.api.exception.TheatreAccessDeniedException;
import com.cineswift.theatre.api.model.AuditoriumStatus;
import com.cineswift.theatre.api.model.TheatreStatus;
import com.cineswift.theatre.api.spi.TheatreLayoutGuard;
import com.cineswift.theatre.internal.mapper.SectionMapper;
import com.cineswift.theatre.internal.model.Auditorium;
import com.cineswift.theatre.internal.model.Section;
import com.cineswift.theatre.internal.model.Theatre;
import com.cineswift.theatre.internal.repository.AuditoriumRepository;
import com.cineswift.theatre.internal.repository.SeatRepository;
import com.cineswift.theatre.internal.repository.SectionRepository;
import com.cineswift.theatre.internal.repository.TheatreRepository;
import com.cineswift.theatre.internal.service.SectionServiceImpl;
import com.cineswift.user.api.dto.UserResponse;
import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
import com.cineswift.user.api.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SectionServiceTest {

    @Mock
    private SectionRepository sectionRepository;

    @Mock
    private AuditoriumRepository auditoriumRepository;

    @Mock
    private SeatRepository seatRepository;

    @Mock
    private TheatreRepository theatreRepository;

    @Mock
    private UserService userService;

    @Mock
    private SectionMapper sectionMapper;

    @Mock
    private TheatreLayoutGuard theatreLayoutGuard;

    @InjectMocks
    private SectionServiceImpl sectionService;

    @BeforeEach
    void setup() {
        ReflectionTestUtils.setField(sectionService, "layoutGuards", List.of(theatreLayoutGuard));
    }

    @Test
    @DisplayName("createSection succeeds for authorized host")
    void createSectionSuccess() {
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(5L).theatreStatus(TheatreStatus.ACTIVE).build();
        Auditorium aud = Auditorium.builder().auditoriumId(20L).theatre(theatre).auditoriumStatus(AuditoriumStatus.ACTIVE).build();
        CreateSectionRequest req = new CreateSectionRequest("Premium");

        Section saved = Section.builder().sectionId(30L).auditorium(aud).sectionName("PREMIUM").build();
        SectionResponse res = SectionResponse.builder().sectionId(30L).sectionName("PREMIUM").build();

        when(auditoriumRepository.findById(20L)).thenReturn(Optional.of(aud));
        when(theatreRepository.findById(10L)).thenReturn(Optional.of(theatre));
        when(userService.lockUserForShare(5L)).thenReturn(UserResponse.builder()
                .userId(5L)
                .role(UserRole.HOST)
                .accountStatus(UserAccountStatus.ACTIVE)
                .build());
        when(sectionRepository.existsByAuditoriumAuditoriumIdAndSectionName(20L, "PREMIUM")).thenReturn(false);
        when(sectionRepository.save(any(Section.class))).thenReturn(saved);
        when(sectionMapper.toResponse(saved)).thenReturn(res);

        SectionResponse actual = sectionService.createSection(20L, req, 5L, false);

        assertThat(actual.getSectionId()).isEqualTo(30L);
    }

    @Test
    @DisplayName("createSection throws DuplicateResourceException for duplicate section name")
    void createSectionDuplicateThrows() {
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(5L).theatreStatus(TheatreStatus.ACTIVE).build();
        Auditorium aud = Auditorium.builder().auditoriumId(20L).theatre(theatre).auditoriumStatus(AuditoriumStatus.ACTIVE).build();
        CreateSectionRequest req = new CreateSectionRequest("Premium");

        when(auditoriumRepository.findById(20L)).thenReturn(Optional.of(aud));
        when(theatreRepository.findById(10L)).thenReturn(Optional.of(theatre));
        when(userService.lockUserForShare(5L)).thenReturn(UserResponse.builder()
                .userId(5L)
                .role(UserRole.HOST)
                .accountStatus(UserAccountStatus.ACTIVE)
                .build());
        when(sectionRepository.existsByAuditoriumAuditoriumIdAndSectionName(20L, "PREMIUM")).thenReturn(true);

        assertThatThrownBy(() -> sectionService.createSection(20L, req, 5L, false))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("already exists in auditorium 20");
    }

    @Test
    @DisplayName("createSection throws TheatreAccessDeniedException for unauthorized user")
    void createSectionUnauthorizedThrows() {
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(5L).build();
        Auditorium aud = Auditorium.builder().auditoriumId(20L).theatre(theatre).build();
        CreateSectionRequest req = new CreateSectionRequest("Premium");

        when(auditoriumRepository.findById(20L)).thenReturn(Optional.of(aud));

        assertThatThrownBy(() -> sectionService.createSection(20L, req, 99L, false))
                .isInstanceOf(TheatreAccessDeniedException.class);
    }

    @Test
    @DisplayName("deleteSection soft-deletes section and cascades DELETED to seats for admin")
    void deleteSectionSoftDeletesAndCascades() {
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(5L).build();
        Auditorium aud = Auditorium.builder().auditoriumId(20L).theatre(theatre).build();
        Section section = Section.builder().sectionId(30L).auditorium(aud).sectionStatus(com.cineswift.theatre.api.model.SectionStatus.ACTIVE).build();
        com.cineswift.theatre.internal.model.Seat seat = com.cineswift.theatre.internal.model.Seat.builder().seatId(40L).section(section).seatStatus(com.cineswift.theatre.api.model.SeatStatus.ACTIVE).build();

        when(sectionRepository.findById(30L)).thenReturn(Optional.of(section));
        when(auditoriumRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(aud));
        when(seatRepository.findBySectionSectionIdOrderBySeatIdAscForUpdate(30L)).thenReturn(java.util.List.of(seat));

        sectionService.deleteSection(30L, 1L, true);

        assertThat(section.getSectionStatus()).isEqualTo(com.cineswift.theatre.api.model.SectionStatus.DELETED);
        assertThat(seat.getSeatStatus()).isEqualTo(com.cineswift.theatre.api.model.SeatStatus.DELETED);
        verify(sectionRepository).save(section);
        verify(seatRepository).saveAll(java.util.List.of(seat));
    }

    @Test
    @DisplayName("deleteSection throws TheatreAccessDeniedException for non-admin")
    void deleteSectionNonAdminThrowsAccessDenied() {
        assertThatThrownBy(() -> sectionService.deleteSection(30L, 5L, false))
                .isInstanceOf(TheatreAccessDeniedException.class)
                .hasMessageContaining("Only administrators can delete sections");
    }

    @Test
    @DisplayName("reactivateSection succeeds for host owning inactive section with active parents")
    void reactivateSection_hostOwnInactiveSection_succeeds() {
        Long hostUserId = 5L;
        Long theatreId = 10L;
        Long auditoriumId = 20L;
        Long sectionId = 30L;

        Theatre theatre = Theatre.builder().theatreId(theatreId).ownerUserId(hostUserId).theatreStatus(TheatreStatus.ACTIVE).build();
        Auditorium aud = Auditorium.builder().auditoriumId(auditoriumId).theatre(theatre).auditoriumStatus(AuditoriumStatus.ACTIVE).build();
        Section section = Section.builder().sectionId(sectionId).auditorium(aud).sectionName("PREMIUM").sectionStatus(com.cineswift.theatre.api.model.SectionStatus.INACTIVE).build();
        Section saved = Section.builder().sectionId(sectionId).auditorium(aud).sectionName("PREMIUM").sectionStatus(com.cineswift.theatre.api.model.SectionStatus.ACTIVE).build();
        SectionResponse res = SectionResponse.builder().sectionId(sectionId).sectionName("PREMIUM").sectionStatus(com.cineswift.theatre.api.model.SectionStatus.ACTIVE).build();

        when(sectionRepository.findById(sectionId)).thenReturn(Optional.of(section));
        when(userService.lockUserForShare(hostUserId)).thenReturn(UserResponse.builder()
                .userId(hostUserId).role(UserRole.HOST).accountStatus(UserAccountStatus.ACTIVE).build());
        when(theatreRepository.findByIdForShare(theatreId)).thenReturn(Optional.of(theatre));
        when(auditoriumRepository.findByIdForShare(auditoriumId)).thenReturn(Optional.of(aud));
        when(sectionRepository.findByIdForUpdate(sectionId)).thenReturn(Optional.of(section));
        when(sectionRepository.save(any(Section.class))).thenReturn(saved);
        when(sectionMapper.toResponse(saved)).thenReturn(res);

        SectionResponse actual = sectionService.reactivateSection(sectionId, hostUserId, false);

        assertThat(actual.getSectionStatus()).isEqualTo(com.cineswift.theatre.api.model.SectionStatus.ACTIVE);
        assertThat(section.getSectionStatus()).isEqualTo(com.cineswift.theatre.api.model.SectionStatus.ACTIVE);
        verify(sectionRepository).save(section);
    }

    @Test
    @DisplayName("reactivateSection: non-admin receives SectionNotFoundException for DELETED section before ownership check")
    void reactivateSection_hostDeletedSection_throwsSectionNotFoundException() {
        Long hostUserId = 5L;
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(hostUserId).theatreStatus(TheatreStatus.ACTIVE).build();
        Auditorium aud = Auditorium.builder().auditoriumId(20L).theatre(theatre).auditoriumStatus(AuditoriumStatus.ACTIVE).build();
        Section deletedSection = Section.builder().sectionId(30L).auditorium(aud).sectionStatus(com.cineswift.theatre.api.model.SectionStatus.DELETED).build();

        when(sectionRepository.findById(30L)).thenReturn(Optional.of(deletedSection));

        assertThatThrownBy(() -> sectionService.reactivateSection(30L, hostUserId, false))
                .isInstanceOf(SectionNotFoundException.class);
    }

    @Test
    @DisplayName("reactivateSection: host receives TheatreAccessDeniedException for another host's section")
    void reactivateSection_hostOtherHostSection_throwsTheatreAccessDeniedException() {
        Long ownerHostId = 5L;
        Long otherHostId = 99L;
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(ownerHostId).theatreStatus(TheatreStatus.ACTIVE).build();
        Auditorium aud = Auditorium.builder().auditoriumId(20L).theatre(theatre).auditoriumStatus(AuditoriumStatus.ACTIVE).build();
        Section section = Section.builder().sectionId(30L).auditorium(aud).sectionStatus(com.cineswift.theatre.api.model.SectionStatus.INACTIVE).build();

        when(sectionRepository.findById(30L)).thenReturn(Optional.of(section));

        assertThatThrownBy(() -> sectionService.reactivateSection(30L, otherHostId, false))
                .isInstanceOf(TheatreAccessDeniedException.class)
                .hasMessageContaining("does not have ownership permission");
    }

    @Test
    @DisplayName("reactivateSection: admin on DELETED section receives ConflictException directing to restore endpoint")
    void reactivateSection_adminDeletedSection_throwsConflictException() {
        Long adminId = 1L;
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(5L).theatreStatus(TheatreStatus.ACTIVE).build();
        Auditorium aud = Auditorium.builder().auditoriumId(20L).theatre(theatre).auditoriumStatus(AuditoriumStatus.ACTIVE).build();
        Section deletedSection = Section.builder().sectionId(30L).auditorium(aud).sectionStatus(com.cineswift.theatre.api.model.SectionStatus.DELETED).build();

        when(sectionRepository.findById(30L)).thenReturn(Optional.of(deletedSection));

        assertThatThrownBy(() -> sectionService.reactivateSection(30L, adminId, true))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Cannot reactivate a DELETED section; use the restore endpoint instead");
    }

    @Test
    @DisplayName("reactivateSection: blocked when parent theatre is INACTIVE")
    void reactivateSection_parentTheatreInactive_throwsConflictException() {
        Long hostUserId = 5L;
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(hostUserId).theatreStatus(TheatreStatus.INACTIVE).build();
        Auditorium aud = Auditorium.builder().auditoriumId(20L).theatre(theatre).auditoriumStatus(AuditoriumStatus.ACTIVE).build();
        Section section = Section.builder().sectionId(30L).auditorium(aud).sectionStatus(com.cineswift.theatre.api.model.SectionStatus.INACTIVE).build();

        when(sectionRepository.findById(30L)).thenReturn(Optional.of(section));
        when(userService.lockUserForShare(hostUserId)).thenReturn(UserResponse.builder()
                .userId(hostUserId).role(UserRole.HOST).accountStatus(UserAccountStatus.ACTIVE).build());
        when(theatreRepository.findByIdForShare(10L)).thenReturn(Optional.of(theatre));

        assertThatThrownBy(() -> sectionService.reactivateSection(30L, hostUserId, false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("parent theatre is INACTIVE");
    }

    @Test
    @DisplayName("reactivateSection: blocked when parent auditorium is INACTIVE")
    void reactivateSection_parentAuditoriumInactive_throwsConflictException() {
        Long hostUserId = 5L;
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(hostUserId).theatreStatus(TheatreStatus.ACTIVE).build();
        Auditorium aud = Auditorium.builder().auditoriumId(20L).theatre(theatre).auditoriumStatus(AuditoriumStatus.INACTIVE).build();
        Section section = Section.builder().sectionId(30L).auditorium(aud).sectionStatus(com.cineswift.theatre.api.model.SectionStatus.INACTIVE).build();

        when(sectionRepository.findById(30L)).thenReturn(Optional.of(section));
        when(userService.lockUserForShare(hostUserId)).thenReturn(UserResponse.builder()
                .userId(hostUserId).role(UserRole.HOST).accountStatus(UserAccountStatus.ACTIVE).build());
        when(theatreRepository.findByIdForShare(10L)).thenReturn(Optional.of(theatre));
        when(auditoriumRepository.findByIdForShare(20L)).thenReturn(Optional.of(aud));

        assertThatThrownBy(() -> sectionService.reactivateSection(30L, hostUserId, false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("parent auditorium is INACTIVE");
    }

    @Test
    @DisplayName("reactivateSection: blocked when host account is not ACTIVE")
    void reactivateSection_hostAccountInactive_throwsConflictException() {
        Long hostUserId = 5L;
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(hostUserId).theatreStatus(TheatreStatus.ACTIVE).build();
        Auditorium aud = Auditorium.builder().auditoriumId(20L).theatre(theatre).auditoriumStatus(AuditoriumStatus.ACTIVE).build();
        Section section = Section.builder().sectionId(30L).auditorium(aud).sectionStatus(com.cineswift.theatre.api.model.SectionStatus.INACTIVE).build();

        when(sectionRepository.findById(30L)).thenReturn(Optional.of(section));
        when(userService.lockUserForShare(hostUserId)).thenReturn(UserResponse.builder()
                .userId(hostUserId).role(UserRole.HOST).accountStatus(UserAccountStatus.SUSPENDED).build());

        assertThatThrownBy(() -> sectionService.reactivateSection(30L, hostUserId, false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("is not an active host");
    }

    @Test
    @DisplayName("reactivateSection is idempotent when already ACTIVE")
    void reactivateSection_alreadyActiveSection_isIdempotent() {
        Long hostUserId = 5L;
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(hostUserId).theatreStatus(TheatreStatus.ACTIVE).build();
        Auditorium aud = Auditorium.builder().auditoriumId(20L).theatre(theatre).auditoriumStatus(AuditoriumStatus.ACTIVE).build();
        Section section = Section.builder().sectionId(30L).auditorium(aud).sectionStatus(com.cineswift.theatre.api.model.SectionStatus.ACTIVE).build();
        SectionResponse res = SectionResponse.builder().sectionId(30L).sectionStatus(com.cineswift.theatre.api.model.SectionStatus.ACTIVE).build();

        when(sectionRepository.findById(30L)).thenReturn(Optional.of(section));
        when(sectionMapper.toResponse(section)).thenReturn(res);

        SectionResponse actual = sectionService.reactivateSection(30L, hostUserId, false);

        assertThat(actual.getSectionStatus()).isEqualTo(com.cineswift.theatre.api.model.SectionStatus.ACTIVE);
        verify(sectionRepository, never()).save(any());
    }

    @Test
    @DisplayName("createSection throws AuditoriumNotFoundException when parent auditorium does not exist")
    void createSectionParentAuditoriumNotFoundThrows() {
        CreateSectionRequest req = new CreateSectionRequest("Balcony");
        when(auditoriumRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> sectionService.createSection(999L, req, 5L, false))
                .isInstanceOf(AuditoriumNotFoundException.class);
    }
}
