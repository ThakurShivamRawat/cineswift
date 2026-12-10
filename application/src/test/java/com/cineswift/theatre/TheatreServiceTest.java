package com.cineswift.theatre;

import com.cineswift.common.exception.ConflictException;
import com.cineswift.theatre.api.dto.CreateTheatreRequest;
import com.cineswift.theatre.api.dto.TheatreManagementResponse;
import com.cineswift.theatre.api.dto.TheatrePublicResponse;
import com.cineswift.theatre.api.dto.UpdateTheatreRequest;
import com.cineswift.theatre.api.exception.TheatreAccessDeniedException;
import com.cineswift.theatre.api.exception.TheatreNotFoundException;
import com.cineswift.theatre.api.model.TheatreStatus;
import com.cineswift.theatre.internal.mapper.TheatreMapper;
import com.cineswift.theatre.internal.model.Theatre;
import com.cineswift.theatre.internal.repository.TheatreRepository;
import com.cineswift.theatre.internal.service.TheatreServiceImpl;
import com.cineswift.user.api.service.UserService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TheatreServiceTest {

    @Mock
    private TheatreRepository theatreRepository;

    @Mock
    private TheatreMapper theatreMapper;

    @Mock
    private UserService userService;

    @InjectMocks
    private TheatreServiceImpl theatreService;

    @Test
    @DisplayName("Host creates theatre with own ID as owner")
    void hostCreatesTheatre() {
        CreateTheatreRequest req = new CreateTheatreRequest(
                "Grand Cinema",
                12.9716,
                77.5946,
                "Karnataka",
                "MG Road",
                "Central",
                "560001",
                "Bangalore",
                null
        );

        Theatre saved = Theatre.builder().theatreId(10L).ownerUserId(5L).theatreName("Grand Cinema").build();
        TheatreManagementResponse res = TheatreManagementResponse.builder().theatreId(10L).theatreName("Grand Cinema").build();

        when(theatreRepository.save(any(Theatre.class))).thenReturn(saved);
        when(theatreMapper.toManagementResponse(saved)).thenReturn(res);

        TheatreManagementResponse actual = theatreService.createTheatre(req, 5L, false);

        assertThat(actual.getTheatreId()).isEqualTo(10L);
        verify(theatreRepository).save(any(Theatre.class));
    }

    @Test
    @DisplayName("Admin creates theatre for active host")
    void adminCreatesTheatreForHost() {
        CreateTheatreRequest req = new CreateTheatreRequest(
                "Grand Cinema",
                12.9716,
                77.5946,
                "Karnataka",
                "MG Road",
                "Central",
                "560001",
                "Bangalore",
                8L
        );

        Theatre saved = Theatre.builder().theatreId(10L).ownerUserId(8L).theatreName("Grand Cinema").build();
        TheatreManagementResponse res = TheatreManagementResponse.builder().theatreId(10L).theatreName("Grand Cinema").build();

        when(userService.existsActiveHostById(8L)).thenReturn(true);
        when(theatreRepository.save(any(Theatre.class))).thenReturn(saved);
        when(theatreMapper.toManagementResponse(saved)).thenReturn(res);

        TheatreManagementResponse actual = theatreService.createTheatre(req, 1L, true);

        assertThat(actual.getTheatreId()).isEqualTo(10L);
        verify(theatreRepository).save(any(Theatre.class));
    }

    @Test
    @DisplayName("Admin creating theatre with invalid host throws IllegalArgumentException")
    void adminCreatesTheatreWithInvalidHostThrows() {
        CreateTheatreRequest req = new CreateTheatreRequest(
                "Grand Cinema",
                12.9716,
                77.5946,
                "Karnataka",
                "MG Road",
                "Central",
                "560001",
                "Bangalore",
                99L
        );

        when(userService.existsActiveHostById(99L)).thenReturn(false);

        assertThatThrownBy(() -> theatreService.createTheatre(req, 1L, true))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not an existing active user with HOST role");
    }

    @Test
    @DisplayName("getPublicTheatre returns public DTO for existing theatre")
    void getPublicTheatreReturnsDto() {
        Theatre theatre = Theatre.builder().theatreId(10L).theatreName("Grand Cinema").build();
        TheatrePublicResponse pubRes = TheatrePublicResponse.builder().theatreId(10L).theatreName("Grand Cinema").build();

        when(theatreRepository.findById(10L)).thenReturn(Optional.of(theatre));
        when(theatreMapper.toPublicResponse(theatre)).thenReturn(pubRes);

        TheatrePublicResponse res = theatreService.getPublicTheatre(10L);
        assertThat(res.getTheatreId()).isEqualTo(10L);
    }

    @Test
    @DisplayName("getPublicTheatre throws TheatreNotFoundException when missing")
    void getPublicTheatreThrowsNotFound() {
        when(theatreRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> theatreService.getPublicTheatre(99L))
                .isInstanceOf(TheatreNotFoundException.class);
    }

    @Test
    @DisplayName("getManagementTheatre throws TheatreAccessDeniedException for non-owner non-admin")
    void getManagementTheatreDeniedForNonOwner() {
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(5L).build();
        when(theatreRepository.findById(10L)).thenReturn(Optional.of(theatre));

        assertThatThrownBy(() -> theatreService.getManagementTheatre(10L, 99L, false))
                .isInstanceOf(TheatreAccessDeniedException.class);
    }

    @Test
    @DisplayName("updateTheatre updates fields and saves when authorized")
    void updateTheatreUpdatesFields() {
        Theatre theatre = Theatre.builder()
                .theatreId(10L)
                .ownerUserId(5L)
                .theatreName("Old Name")
                .theatreStatus(TheatreStatus.ACTIVE)
                .build();

        UpdateTheatreRequest req = new UpdateTheatreRequest(
                "New Name",
                12.9716,
                77.5946,
                "Karnataka",
                "New Road",
                "New Loc",
                "560002",
                "Bangalore",
                TheatreStatus.ACTIVE
        );

        TheatreManagementResponse res = TheatreManagementResponse.builder().theatreId(10L).theatreName("New Name").build();

        when(theatreRepository.findById(10L)).thenReturn(Optional.of(theatre));
        when(theatreRepository.save(theatre)).thenReturn(theatre);
        when(theatreMapper.toManagementResponse(theatre)).thenReturn(res);

        TheatreManagementResponse actual = theatreService.updateTheatre(10L, req, 5L, false);

        assertThat(actual.getTheatreName()).isEqualTo("New Name");
        assertThat(theatre.getTheatreName()).isEqualTo("New Name");
    }

    @Test
    @DisplayName("deactivateTheatre sets status to INACTIVE")
    void deactivateTheatreSetsInactive() {
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(5L).theatreStatus(TheatreStatus.ACTIVE).build();
        when(theatreRepository.findById(10L)).thenReturn(Optional.of(theatre));

        theatreService.deactivateTheatre(10L, 5L, false);

        assertThat(theatre.getTheatreStatus()).isEqualTo(TheatreStatus.INACTIVE);
        verify(theatreRepository).save(theatre);
    }

    @Test
    @DisplayName("Host attempting to transfer theatre ownership throws TheatreAccessDeniedException")
    void hostCannotTransferOwnershipThrows() {
        UpdateTheatreRequest req = new UpdateTheatreRequest(
                "Cinema", 12.0, 77.0, "KA", "Road", "Loc", "560001", "City", TheatreStatus.ACTIVE, 99L);

        assertThatThrownBy(() -> theatreService.updateTheatre(10L, req, 5L, false))
                .isInstanceOf(TheatreAccessDeniedException.class)
                .hasMessageContaining("Hosts cannot transfer theatre ownership");
    }

    @Test
    @DisplayName("Admin ownership transfer fails when new owner is not an active host")
    void adminTransferFailsWhenNewOwnerNotActiveHost() {
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(5L).theatreName("Cinema").theatreStatus(TheatreStatus.ACTIVE).build();
        UpdateTheatreRequest req = new UpdateTheatreRequest(
                "Cinema", 12.0, 77.0, "KA", "Road", "Loc", "560001", "City", TheatreStatus.ACTIVE, 99L);

        when(theatreRepository.findById(10L)).thenReturn(Optional.of(theatre));
        when(theatreRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(theatre));
        when(userService.lockAndValidateActiveHost(99L)).thenThrow(new ConflictException("Target user 99 is not an active host"));

        assertThatThrownBy(() -> theatreService.updateTheatre(10L, req, 1L, true))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Target user 99 is not an active host");
    }

    @Test
    @DisplayName("Admin ownership transfer succeeds for active host and preserves theatre status")
    void adminTransferSucceedsForActiveHost() {
        Theatre theatre = Theatre.builder().theatreId(10L).ownerUserId(5L).theatreName("Cinema").theatreStatus(TheatreStatus.ACTIVE).build();
        UpdateTheatreRequest req = new UpdateTheatreRequest(
                "Cinema Transferred", 12.0, 77.0, "KA", "Road", "Loc", "560001", "City", TheatreStatus.ACTIVE, 8L);
        Theatre saved = Theatre.builder().theatreId(10L).ownerUserId(8L).theatreName("Cinema Transferred").theatreStatus(TheatreStatus.ACTIVE).build();
        TheatreManagementResponse res = TheatreManagementResponse.builder().theatreId(10L).theatreName("Cinema Transferred").ownerUserId(8L).theatreStatus(TheatreStatus.ACTIVE).build();

        when(theatreRepository.findById(10L)).thenReturn(Optional.of(theatre));
        when(theatreRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(theatre));
        when(theatreRepository.save(theatre)).thenReturn(saved);
        when(theatreMapper.toManagementResponse(saved)).thenReturn(res);

        TheatreManagementResponse actual = theatreService.updateTheatre(10L, req, 1L, true);

        assertThat(actual.getOwnerUserId()).isEqualTo(8L);
        assertThat(theatre.getOwnerUserId()).isEqualTo(8L);
        assertThat(theatre.getTheatreStatus()).isEqualTo(TheatreStatus.ACTIVE);
        verify(userService).lockAndValidateActiveHost(8L);
        verify(theatreRepository).save(theatre);
    }
}
