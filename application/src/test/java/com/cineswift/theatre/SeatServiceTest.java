package com.cineswift.theatre;

import com.cineswift.common.exception.ConflictException;
import com.cineswift.theatre.api.dto.CreateSeatRequest;
import com.cineswift.theatre.api.dto.SeatResponse;
import com.cineswift.theatre.api.dto.UpdateSeatRequest;
import com.cineswift.theatre.api.exception.DuplicateResourceException;
import com.cineswift.theatre.api.exception.SeatNotFoundException;
import com.cineswift.theatre.api.exception.SectionNotFoundException;
import com.cineswift.theatre.api.exception.TheatreAccessDeniedException;
import com.cineswift.theatre.api.model.AuditoriumStatus;
import com.cineswift.theatre.api.model.SeatStatus;
import com.cineswift.theatre.api.model.SectionStatus;
import com.cineswift.theatre.api.model.TheatreStatus;
import com.cineswift.theatre.api.spi.TheatreLayoutGuard;
import com.cineswift.theatre.internal.mapper.SeatMapper;
import com.cineswift.theatre.internal.model.Auditorium;
import com.cineswift.theatre.internal.model.Seat;
import com.cineswift.theatre.internal.model.Section;
import com.cineswift.theatre.internal.model.Theatre;
import com.cineswift.theatre.internal.repository.AuditoriumRepository;
import com.cineswift.theatre.internal.repository.SeatRepository;
import com.cineswift.theatre.internal.repository.SectionRepository;
import com.cineswift.theatre.internal.repository.TheatreRepository;
import com.cineswift.theatre.internal.service.SeatServiceImpl;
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
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SeatServiceTest {

    @Mock
    private SeatRepository seatRepository;

    @Mock
    private SectionRepository sectionRepository;

    @Mock
    private AuditoriumRepository auditoriumRepository;

    @Mock
    private TheatreRepository theatreRepository;

    @Mock
    private UserService userService;

    @Mock
    private SeatMapper seatMapper;

    @Mock
    private TheatreLayoutGuard theatreLayoutGuard;

    @InjectMocks
    private SeatServiceImpl seatService;

    @BeforeEach
    void setup() {
        ReflectionTestUtils.setField(seatService, "layoutGuards", List.of(theatreLayoutGuard));
    }

    @Test
    @DisplayName("createSeat succeeds with valid 0-based coordinates")
    void createSeatSuccess() {
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(5L).theatreStatus(TheatreStatus.ACTIVE).build();
        Auditorium aud = Auditorium.builder().auditoriumId(20L).theatre(theatre).rows(10).columns(15).auditoriumStatus(AuditoriumStatus.ACTIVE).build();
        Section section = Section.builder().sectionId(30L).auditorium(aud).sectionStatus(SectionStatus.ACTIVE).build();

        CreateSeatRequest req = new CreateSeatRequest("A", 1, 0, 0);

        Seat saved = Seat.builder().seatId(40L).section(section).auditorium(aud).rowName("A").seatPosition(1).gridRow(0).gridCol(0).build();
        SeatResponse res = SeatResponse.builder().seatId(40L).rowName("A").seatPosition(1).gridRow(0).gridCol(0).build();

        when(sectionRepository.findById(30L)).thenReturn(Optional.of(section));
        when(auditoriumRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(aud));
        when(theatreRepository.findByIdForShare(10L)).thenReturn(Optional.of(theatre));
        when(sectionRepository.findByIdForShare(30L)).thenReturn(Optional.of(section));
        when(userService.lockUserForShare(5L)).thenReturn(UserResponse.builder()
                .userId(5L)
                .role(UserRole.HOST)
                .accountStatus(UserAccountStatus.ACTIVE)
                .build());
        when(seatRepository.existsOtherNonDeletedByAuditoriumAndGrid(20L, 0, 0, -1L)).thenReturn(false);
        when(seatRepository.existsOtherNonDeletedBySectionAndPhysicalPosition(30L, "A", 1, -1L)).thenReturn(false);
        when(seatRepository.save(any(Seat.class))).thenReturn(saved);
        when(seatMapper.toResponse(saved)).thenReturn(res);

        SeatResponse actual = seatService.createSeat(30L, req, 5L, false);

        assertThat(actual.getSeatId()).isEqualTo(40L);
    }

    @Test
    @DisplayName("createSeat throws IllegalArgumentException when gridRow exceeds auditorium rows")
    void createSeatRowExceedsBoundsThrows() {
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(5L).theatreStatus(TheatreStatus.ACTIVE).build();
        Auditorium aud = Auditorium.builder().auditoriumId(20L).theatre(theatre).rows(5).columns(10).auditoriumStatus(AuditoriumStatus.ACTIVE).build();
        Section section = Section.builder().sectionId(30L).auditorium(aud).sectionStatus(SectionStatus.ACTIVE).build();

        CreateSeatRequest req = new CreateSeatRequest("F", 1, 5, 0);

        when(sectionRepository.findById(30L)).thenReturn(Optional.of(section));
        when(auditoriumRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(aud));
        when(theatreRepository.findByIdForShare(10L)).thenReturn(Optional.of(theatre));
        when(sectionRepository.findByIdForShare(30L)).thenReturn(Optional.of(section));
        when(userService.lockUserForShare(5L)).thenReturn(UserResponse.builder()
                .userId(5L)
                .role(UserRole.HOST)
                .accountStatus(UserAccountStatus.ACTIVE)
                .build());

        assertThatThrownBy(() -> seatService.createSeat(30L, req, 5L, false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("gridRow 5 is out of bounds");
    }

    @Test
    @DisplayName("createSeat throws IllegalArgumentException when gridCol exceeds auditorium columns")
    void createSeatColExceedsBoundsThrows() {
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(5L).theatreStatus(TheatreStatus.ACTIVE).build();
        Auditorium aud = Auditorium.builder().auditoriumId(20L).theatre(theatre).rows(5).columns(10).auditoriumStatus(AuditoriumStatus.ACTIVE).build();
        Section section = Section.builder().sectionId(30L).auditorium(aud).sectionStatus(SectionStatus.ACTIVE).build();

        CreateSeatRequest req = new CreateSeatRequest("A", 11, 0, 10);

        when(sectionRepository.findById(30L)).thenReturn(Optional.of(section));
        when(auditoriumRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(aud));
        when(theatreRepository.findByIdForShare(10L)).thenReturn(Optional.of(theatre));
        when(sectionRepository.findByIdForShare(30L)).thenReturn(Optional.of(section));
        when(userService.lockUserForShare(5L)).thenReturn(UserResponse.builder()
                .userId(5L)
                .role(UserRole.HOST)
                .accountStatus(UserAccountStatus.ACTIVE)
                .build());

        assertThatThrownBy(() -> seatService.createSeat(30L, req, 5L, false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("gridCol 10 is out of bounds");
    }

    @Test
    @DisplayName("createSeat throws DuplicateResourceException when physical seat already exists in section")
    void createSeatDuplicatePhysicalThrows() {
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(5L).theatreStatus(TheatreStatus.ACTIVE).build();
        Auditorium aud = Auditorium.builder().auditoriumId(20L).theatre(theatre).rows(10).columns(15).auditoriumStatus(AuditoriumStatus.ACTIVE).build();
        Section section = Section.builder().sectionId(30L).auditorium(aud).sectionStatus(SectionStatus.ACTIVE).build();

        CreateSeatRequest req = new CreateSeatRequest("A", 1, 0, 0);

        when(sectionRepository.findById(30L)).thenReturn(Optional.of(section));
        when(auditoriumRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(aud));
        when(theatreRepository.findByIdForShare(10L)).thenReturn(Optional.of(theatre));
        when(sectionRepository.findByIdForShare(30L)).thenReturn(Optional.of(section));
        when(userService.lockUserForShare(5L)).thenReturn(UserResponse.builder()
                .userId(5L)
                .role(UserRole.HOST)
                .accountStatus(UserAccountStatus.ACTIVE)
                .build());
        when(seatRepository.existsOtherNonDeletedByAuditoriumAndGrid(20L, 0, 0, -1L)).thenReturn(false);
        when(seatRepository.existsOtherNonDeletedBySectionAndPhysicalPosition(30L, "A", 1, -1L)).thenReturn(true);

        assertThatThrownBy(() -> seatService.createSeat(30L, req, 5L, false))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("Seat 'A1' already exists in section 30");
    }

    @Test
    @DisplayName("createSeat throws DuplicateResourceException when grid coordinate already occupied in auditorium")
    void createSeatDuplicateGridThrows() {
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(5L).theatreStatus(TheatreStatus.ACTIVE).build();
        Auditorium aud = Auditorium.builder().auditoriumId(20L).theatre(theatre).rows(10).columns(15).auditoriumStatus(AuditoriumStatus.ACTIVE).build();
        Section section = Section.builder().sectionId(30L).auditorium(aud).sectionStatus(SectionStatus.ACTIVE).build();

        CreateSeatRequest req = new CreateSeatRequest("B", 1, 0, 0);

        when(sectionRepository.findById(30L)).thenReturn(Optional.of(section));
        when(auditoriumRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(aud));
        when(theatreRepository.findByIdForShare(10L)).thenReturn(Optional.of(theatre));
        when(sectionRepository.findByIdForShare(30L)).thenReturn(Optional.of(section));
        when(userService.lockUserForShare(5L)).thenReturn(UserResponse.builder()
                .userId(5L)
                .role(UserRole.HOST)
                .accountStatus(UserAccountStatus.ACTIVE)
                .build());
        when(seatRepository.existsOtherNonDeletedByAuditoriumAndGrid(20L, 0, 0, -1L)).thenReturn(true);

        assertThatThrownBy(() -> seatService.createSeat(30L, req, 5L, false))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("Seat with grid coordinates (row 0, col 0) already exists in auditorium 20");
    }

    @Test
    @DisplayName("updateSeat allows updating without false self-conflict on identical coordinates")
    void updateSeatSelfUpdateAllowed() {
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(5L).build();
        Auditorium aud = Auditorium.builder().auditoriumId(20L).theatre(theatre).rows(10).columns(15).build();
        Section section = Section.builder().sectionId(30L).auditorium(aud).build();
        Seat seat = Seat.builder().seatId(40L).section(section).auditorium(aud).rowName("A").seatPosition(1).gridRow(0).gridCol(0).build();

        UpdateSeatRequest req = new UpdateSeatRequest("A", 1, 0, 0);

        SeatResponse res = SeatResponse.builder().seatId(40L).rowName("A").seatPosition(1).gridRow(0).gridCol(0).build();

        when(seatRepository.findById(40L)).thenReturn(Optional.of(seat));
        when(seatRepository.save(seat)).thenReturn(seat);
        when(seatMapper.toResponse(seat)).thenReturn(res);

        SeatResponse actual = seatService.updateSeat(40L, req, 5L, false);

        assertThat(actual.getSeatId()).isEqualTo(40L);
        verify(seatRepository).save(seat);
    }

    @Test
    @DisplayName("deleteSeat soft-deletes seat for admin")
    void deleteSeatSuccess() {
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(5L).build();
        Auditorium aud = Auditorium.builder().auditoriumId(20L).theatre(theatre).build();
        Section section = Section.builder().sectionId(30L).auditorium(aud).build();
        Seat seat = Seat.builder().seatId(40L).section(section).auditorium(aud).seatStatus(SeatStatus.ACTIVE).build();

        when(seatRepository.findById(40L)).thenReturn(Optional.of(seat));

        seatService.deleteSeat(40L, 1L, true);

        assertThat(seat.getSeatStatus()).isEqualTo(SeatStatus.DELETED);
        verify(seatRepository).save(seat);
    }

    @Test
    @DisplayName("deleteSeat throws TheatreAccessDeniedException for non-admin")
    void deleteSeatNonAdminThrowsAccessDenied() {
        assertThatThrownBy(() -> seatService.deleteSeat(40L, 5L, false))
                .isInstanceOf(TheatreAccessDeniedException.class)
                .hasMessageContaining("Only administrators can delete seats");
    }

    @Test
    @DisplayName("reactivateSeat succeeds for host owning inactive seat with active parents and passing layout guard")
    void reactivateSeat_hostOwnInactiveSeat_succeeds() {
        Long hostUserId = 5L;
        Long theatreId = 10L;
        Long auditoriumId = 20L;
        Long sectionId = 30L;
        Long seatId = 40L;

        Theatre theatre = Theatre.builder().theatreId(theatreId).ownerUserId(hostUserId).theatreStatus(TheatreStatus.ACTIVE).build();
        Auditorium aud = Auditorium.builder().auditoriumId(auditoriumId).theatre(theatre).auditoriumStatus(AuditoriumStatus.ACTIVE).rows(10).columns(15).build();
        Section section = Section.builder().sectionId(sectionId).auditorium(aud).sectionStatus(SectionStatus.ACTIVE).build();
        Seat seat = Seat.builder().seatId(seatId).section(section).auditorium(aud).rowName("A").seatPosition(1).gridRow(0).gridCol(0).seatStatus(SeatStatus.INACTIVE).build();
        Seat saved = Seat.builder().seatId(seatId).section(section).auditorium(aud).rowName("A").seatPosition(1).gridRow(0).gridCol(0).seatStatus(SeatStatus.ACTIVE).build();
        SeatResponse res = SeatResponse.builder().seatId(seatId).seatStatus(SeatStatus.ACTIVE).build();

        when(seatRepository.findById(seatId)).thenReturn(Optional.of(seat));
        when(userService.lockUserForShare(hostUserId)).thenReturn(UserResponse.builder()
                .userId(hostUserId).role(UserRole.HOST).accountStatus(UserAccountStatus.ACTIVE).build());
        when(theatreRepository.findByIdForShare(theatreId)).thenReturn(Optional.of(theatre));
        when(auditoriumRepository.findByIdForUpdate(auditoriumId)).thenReturn(Optional.of(aud));
        when(sectionRepository.findByIdForShare(sectionId)).thenReturn(Optional.of(section));
        when(seatRepository.findByIdForUpdate(seatId)).thenReturn(Optional.of(seat));
        when(seatRepository.save(any(Seat.class))).thenReturn(saved);
        when(seatMapper.toResponse(saved)).thenReturn(res);

        SeatResponse actual = seatService.reactivateSeat(seatId, hostUserId, false);

        assertThat(actual.getSeatStatus()).isEqualTo(SeatStatus.ACTIVE);
        assertThat(seat.getSeatStatus()).isEqualTo(SeatStatus.ACTIVE);
        verify(seatRepository).save(seat);
    }

    @Test
    @DisplayName("reactivateSeat: non-admin receives SeatNotFoundException for DELETED seat before ownership check")
    void reactivateSeat_hostDeletedSeat_throwsSeatNotFoundException() {
        Long hostUserId = 5L;
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(hostUserId).theatreStatus(TheatreStatus.ACTIVE).build();
        Auditorium aud = Auditorium.builder().auditoriumId(20L).theatre(theatre).auditoriumStatus(AuditoriumStatus.ACTIVE).build();
        Section section = Section.builder().sectionId(30L).auditorium(aud).sectionStatus(SectionStatus.ACTIVE).build();
        Seat deletedSeat = Seat.builder().seatId(40L).section(section).auditorium(aud).seatStatus(SeatStatus.DELETED).build();

        when(seatRepository.findById(40L)).thenReturn(Optional.of(deletedSeat));

        assertThatThrownBy(() -> seatService.reactivateSeat(40L, hostUserId, false))
                .isInstanceOf(SeatNotFoundException.class);
    }

    @Test
    @DisplayName("reactivateSeat: host receives TheatreAccessDeniedException for another host's seat")
    void reactivateSeat_hostOtherHostSeat_throwsTheatreAccessDeniedException() {
        Long ownerHostId = 5L;
        Long otherHostId = 99L;
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(ownerHostId).theatreStatus(TheatreStatus.ACTIVE).build();
        Auditorium aud = Auditorium.builder().auditoriumId(20L).theatre(theatre).auditoriumStatus(AuditoriumStatus.ACTIVE).build();
        Section section = Section.builder().sectionId(30L).auditorium(aud).sectionStatus(SectionStatus.ACTIVE).build();
        Seat seat = Seat.builder().seatId(40L).section(section).auditorium(aud).seatStatus(SeatStatus.INACTIVE).build();

        when(seatRepository.findById(40L)).thenReturn(Optional.of(seat));

        assertThatThrownBy(() -> seatService.reactivateSeat(40L, otherHostId, false))
                .isInstanceOf(TheatreAccessDeniedException.class)
                .hasMessageContaining("does not have ownership permission");
    }

    @Test
    @DisplayName("reactivateSeat: admin on DELETED seat receives ConflictException directing to restore endpoint")
    void reactivateSeat_adminDeletedSeat_throwsConflictException() {
        Long adminId = 1L;
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(5L).theatreStatus(TheatreStatus.ACTIVE).build();
        Auditorium aud = Auditorium.builder().auditoriumId(20L).theatre(theatre).auditoriumStatus(AuditoriumStatus.ACTIVE).build();
        Section section = Section.builder().sectionId(30L).auditorium(aud).sectionStatus(SectionStatus.ACTIVE).build();
        Seat deletedSeat = Seat.builder().seatId(40L).section(section).auditorium(aud).seatStatus(SeatStatus.DELETED).build();

        when(seatRepository.findById(40L)).thenReturn(Optional.of(deletedSeat));

        assertThatThrownBy(() -> seatService.reactivateSeat(40L, adminId, true))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Cannot reactivate a DELETED seat; use the restore endpoint instead");
    }

    @Test
    @DisplayName("reactivateSeat: blocked when parent section is INACTIVE")
    void reactivateSeat_parentSectionInactive_throwsConflictException() {
        Long hostUserId = 5L;
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(hostUserId).theatreStatus(TheatreStatus.ACTIVE).build();
        Auditorium aud = Auditorium.builder().auditoriumId(20L).theatre(theatre).auditoriumStatus(AuditoriumStatus.ACTIVE).build();
        Section section = Section.builder().sectionId(30L).auditorium(aud).sectionStatus(SectionStatus.INACTIVE).build();
        Seat seat = Seat.builder().seatId(40L).section(section).auditorium(aud).seatStatus(SeatStatus.INACTIVE).build();

        when(seatRepository.findById(40L)).thenReturn(Optional.of(seat));
        when(userService.lockUserForShare(hostUserId)).thenReturn(UserResponse.builder()
                .userId(hostUserId).role(UserRole.HOST).accountStatus(UserAccountStatus.ACTIVE).build());
        when(theatreRepository.findByIdForShare(10L)).thenReturn(Optional.of(theatre));
        when(auditoriumRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(aud));
        when(sectionRepository.findByIdForShare(30L)).thenReturn(Optional.of(section));

        assertThatThrownBy(() -> seatService.reactivateSeat(40L, hostUserId, false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("parent section is INACTIVE");
    }

    @Test
    @DisplayName("reactivateSeat: blocked when parent auditorium is INACTIVE")
    void reactivateSeat_parentAuditoriumInactive_throwsConflictException() {
        Long hostUserId = 5L;
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(hostUserId).theatreStatus(TheatreStatus.ACTIVE).build();
        Auditorium aud = Auditorium.builder().auditoriumId(20L).theatre(theatre).auditoriumStatus(AuditoriumStatus.INACTIVE).build();
        Section section = Section.builder().sectionId(30L).auditorium(aud).sectionStatus(SectionStatus.ACTIVE).build();
        Seat seat = Seat.builder().seatId(40L).section(section).auditorium(aud).seatStatus(SeatStatus.INACTIVE).build();

        when(seatRepository.findById(40L)).thenReturn(Optional.of(seat));
        when(userService.lockUserForShare(hostUserId)).thenReturn(UserResponse.builder()
                .userId(hostUserId).role(UserRole.HOST).accountStatus(UserAccountStatus.ACTIVE).build());
        when(theatreRepository.findByIdForShare(10L)).thenReturn(Optional.of(theatre));
        when(auditoriumRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(aud));

        assertThatThrownBy(() -> seatService.reactivateSeat(40L, hostUserId, false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("parent auditorium is INACTIVE");
    }

    @Test
    @DisplayName("reactivateSeat: blocked when parent theatre is INACTIVE")
    void reactivateSeat_parentTheatreInactive_throwsConflictException() {
        Long hostUserId = 5L;
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(hostUserId).theatreStatus(TheatreStatus.INACTIVE).build();
        Auditorium aud = Auditorium.builder().auditoriumId(20L).theatre(theatre).auditoriumStatus(AuditoriumStatus.ACTIVE).build();
        Section section = Section.builder().sectionId(30L).auditorium(aud).sectionStatus(SectionStatus.ACTIVE).build();
        Seat seat = Seat.builder().seatId(40L).section(section).auditorium(aud).seatStatus(SeatStatus.INACTIVE).build();

        when(seatRepository.findById(40L)).thenReturn(Optional.of(seat));
        when(userService.lockUserForShare(hostUserId)).thenReturn(UserResponse.builder()
                .userId(hostUserId).role(UserRole.HOST).accountStatus(UserAccountStatus.ACTIVE).build());
        when(theatreRepository.findByIdForShare(10L)).thenReturn(Optional.of(theatre));

        assertThatThrownBy(() -> seatService.reactivateSeat(40L, hostUserId, false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("parent theatre is INACTIVE");
    }

    @Test
    @DisplayName("reactivateSeat: permitted even when auditorium has scheduled shows (does not consult layout freeze)")
    void reactivateSeat_layoutFreezeDoesNotBlockReactivation() {
        Long hostUserId = 5L;
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(hostUserId).theatreStatus(TheatreStatus.ACTIVE).build();
        Auditorium aud = Auditorium.builder().auditoriumId(20L).theatre(theatre).auditoriumStatus(AuditoriumStatus.ACTIVE).build();
        Section section = Section.builder().sectionId(30L).auditorium(aud).sectionStatus(SectionStatus.ACTIVE).build();
        Seat seat = Seat.builder().seatId(40L).section(section).auditorium(aud).seatStatus(SeatStatus.INACTIVE).build();
        Seat saved = Seat.builder().seatId(40L).section(section).auditorium(aud).seatStatus(SeatStatus.ACTIVE).build();
        SeatResponse res = SeatResponse.builder().seatId(40L).seatStatus(SeatStatus.ACTIVE).build();

        when(seatRepository.findById(40L)).thenReturn(Optional.of(seat));
        when(userService.lockUserForShare(hostUserId)).thenReturn(UserResponse.builder()
                .userId(hostUserId).role(UserRole.HOST).accountStatus(UserAccountStatus.ACTIVE).build());
        when(theatreRepository.findByIdForShare(10L)).thenReturn(Optional.of(theatre));
        when(auditoriumRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(aud));
        when(sectionRepository.findByIdForShare(30L)).thenReturn(Optional.of(section));
        when(seatRepository.findByIdForUpdate(40L)).thenReturn(Optional.of(seat));
        when(seatRepository.save(any(Seat.class))).thenReturn(saved);
        when(seatMapper.toResponse(saved)).thenReturn(res);

        SeatResponse actual = seatService.reactivateSeat(40L, hostUserId, false);
        assertThat(actual.getSeatStatus()).isEqualTo(SeatStatus.ACTIVE);
        verify(theatreLayoutGuard, never()).validateCanModifyLayout(any());
    }

    @Test
    @DisplayName("reactivateSeat is idempotent when already ACTIVE")
    void reactivateSeat_alreadyActiveSeat_isIdempotent() {
        Long hostUserId = 5L;
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(hostUserId).theatreStatus(TheatreStatus.ACTIVE).build();
        Auditorium aud = Auditorium.builder().auditoriumId(20L).theatre(theatre).auditoriumStatus(AuditoriumStatus.ACTIVE).build();
        Section section = Section.builder().sectionId(30L).auditorium(aud).sectionStatus(SectionStatus.ACTIVE).build();
        Seat seat = Seat.builder().seatId(40L).section(section).auditorium(aud).seatStatus(SeatStatus.ACTIVE).build();
        SeatResponse res = SeatResponse.builder().seatId(40L).seatStatus(SeatStatus.ACTIVE).build();

        when(seatRepository.findById(40L)).thenReturn(Optional.of(seat));
        when(seatMapper.toResponse(seat)).thenReturn(res);

        SeatResponse actual = seatService.reactivateSeat(40L, hostUserId, false);

        assertThat(actual.getSeatStatus()).isEqualTo(SeatStatus.ACTIVE);
        verify(seatRepository, never()).save(any());
    }

    @Test
    @DisplayName("createSeat throws SectionNotFoundException when parent section does not exist")
    void createSeatParentSectionNotFoundThrows() {
        CreateSeatRequest req = new CreateSeatRequest("A", 1, 0, 0);
        when(sectionRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> seatService.createSeat(999L, req, 5L, false))
                .isInstanceOf(SectionNotFoundException.class);
    }
}
