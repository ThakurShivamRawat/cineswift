package com.cineswift.theatre.internal.service;

import com.cineswift.common.exception.ConflictException;
import com.cineswift.theatre.api.dto.CreateSeatRequest;
import com.cineswift.theatre.api.dto.SeatResponse;
import com.cineswift.theatre.api.dto.UpdateSeatRequest;
import com.cineswift.theatre.api.event.TheatreHierarchyStatusChangedEvent;
import com.cineswift.theatre.api.exception.AuditoriumNotFoundException;
import com.cineswift.theatre.api.exception.DuplicateResourceException;
import com.cineswift.theatre.api.exception.SeatNotFoundException;
import com.cineswift.theatre.api.exception.SectionNotFoundException;
import com.cineswift.theatre.api.exception.TheatreAccessDeniedException;
import com.cineswift.theatre.api.exception.TheatreNotFoundException;
import com.cineswift.theatre.api.model.AuditoriumStatus;
import com.cineswift.theatre.api.model.SeatStatus;
import com.cineswift.theatre.api.model.SectionStatus;
import com.cineswift.theatre.api.model.TheatreStatus;
import com.cineswift.theatre.api.service.SeatService;
import com.cineswift.theatre.api.spi.TheatreDeactivationGuard;
import com.cineswift.theatre.api.spi.TheatreInventorySyncHandler;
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
import com.cineswift.user.api.dto.UserResponse;
import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
import com.cineswift.user.api.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class SeatServiceImpl implements SeatService {

    private final SeatRepository seatRepository;
    private final SectionRepository sectionRepository;
    private final AuditoriumRepository auditoriumRepository;
    private final TheatreRepository theatreRepository;
    private final SeatMapper seatMapper;
    private final UserService userService;
    private final List<TheatreDeactivationGuard> deactivationGuards;
    private final List<TheatreLayoutGuard> layoutGuards;
    private final List<TheatreInventorySyncHandler> inventorySyncHandlers;
    private final ApplicationEventPublisher applicationEventPublisher;

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    private void refreshIfPresent(Object entity) {
        if (entityManager != null && entity != null) {
            try {
                entityManager.refresh(entity);
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    @Transactional
    public SeatResponse createSeat(Long sectionId, CreateSeatRequest request, Long authenticatedUserId, boolean isAdmin) {
        // Deterministic Lock Order: User (SHARE) -> Theatre (SHARE) -> Auditorium (UPDATE) -> Section (SHARE)
        Section existing = findSectionById(sectionId);
        Auditorium parentAudi = existing.getAuditorium();
        Theatre parentTheatre = parentAudi.getTheatre();
        Long ownerUserId = parentTheatre.getOwnerUserId();
        validateOwnership(existing, authenticatedUserId, isAdmin);

        UserResponse owner = userService.lockUserForShare(ownerUserId);
        if (owner.getRole() != UserRole.HOST || owner.getAccountStatus() != UserAccountStatus.ACTIVE) {
            throw new ConflictException("Cannot create seat: owner " + ownerUserId + " is not an active host");
        }

        Theatre theatre = theatreRepository.findByIdForShare(parentTheatre.getTheatreId())
                .or(() -> theatreRepository.findById(parentTheatre.getTheatreId()))
                .orElseThrow(() -> new TheatreNotFoundException(parentTheatre.getTheatreId()));
        refreshIfPresent(theatre);

        if (!theatre.getOwnerUserId().equals(ownerUserId)) {
            throw new ConflictException("Theatre owner was modified concurrently");
        }
        if (theatre.getTheatreStatus() != TheatreStatus.ACTIVE) {
            throw new ConflictException("Cannot create seat: parent theatre is " + theatre.getTheatreStatus());
        }

        Auditorium auditorium = auditoriumRepository.findByIdForUpdate(parentAudi.getAuditoriumId())
                .or(() -> auditoriumRepository.findById(parentAudi.getAuditoriumId()))
                .orElseThrow(() -> new AuditoriumNotFoundException(parentAudi.getAuditoriumId()));
        refreshIfPresent(auditorium);

        if (auditorium.getAuditoriumStatus() != AuditoriumStatus.ACTIVE) {
            throw new ConflictException("Cannot create seat: parent auditorium is " + auditorium.getAuditoriumStatus());
        }

        if (layoutGuards == null || layoutGuards.isEmpty()) {
            throw new IllegalStateException("TheatreLayoutGuard is required but not configured");
        }
        for (TheatreLayoutGuard guard : layoutGuards) {
            guard.validateCanModifyLayout(auditorium.getAuditoriumId());
        }

        Section section = sectionRepository.findByIdForShare(sectionId)
                .or(() -> sectionRepository.findById(sectionId))
                .orElseThrow(() -> new SectionNotFoundException(sectionId));
        refreshIfPresent(section);

        if (section.getSectionStatus() != SectionStatus.ACTIVE) {
            throw new ConflictException("Cannot create seat: parent section is " + section.getSectionStatus());
        }

        validateGridBounds(auditorium, request.getGridRow(), request.getGridCol());

        String trimmedRow = request.getRowName() != null ? request.getRowName().trim() : null;

        if (seatRepository.existsOtherNonDeletedByAuditoriumAndGrid(
                auditorium.getAuditoriumId(), request.getGridRow(), request.getGridCol(), -1L)) {
            throw new DuplicateResourceException(String.format(
                    "Seat with grid coordinates (row %d, col %d) already exists in auditorium %d",
                    request.getGridRow(), request.getGridCol(), auditorium.getAuditoriumId()));
        }

        if (seatRepository.existsOtherNonDeletedBySectionAndPhysicalPosition(
                sectionId, trimmedRow, request.getSeatPosition(), -1L)) {
            throw new DuplicateResourceException(String.format(
                    "Seat '%s%d' already exists in section %d",
                    trimmedRow, request.getSeatPosition(), sectionId));
        }

        Seat seat = Seat.builder()
                .section(section)
                .auditorium(auditorium)
                .rowName(trimmedRow)
                .seatPosition(request.getSeatPosition())
                .gridRow(request.getGridRow())
                .gridCol(request.getGridCol())
                .seatStatus(SeatStatus.ACTIVE)
                .build();

        Seat saved = seatRepository.save(seat);
        log.info("Created seat id: {} ({}{}) in section id: {}",
                saved.getSeatId(), saved.getRowName(), saved.getSeatPosition(), sectionId);
        return seatMapper.toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public SeatResponse getSeat(Long seatId) {
        Seat seat = findSeatById(seatId);
        return seatMapper.toResponse(seat);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SeatResponse> getSeatsBySection(Long sectionId) {
        if (!sectionRepository.existsById(sectionId)) {
            throw new SectionNotFoundException(sectionId);
        }
        List<Seat> seats = seatRepository.findBySectionSectionIdOrderBySeatIdAsc(sectionId);
        return seatMapper.toResponseList(seats);
    }

    @Override
    @Transactional
    public SeatResponse updateSeat(Long seatId, UpdateSeatRequest request, Long authenticatedUserId, boolean isAdmin) {
        Seat seat = findSeatById(seatId);
        Section section = seat.getSection();
        Auditorium auditorium = section.getAuditorium();
        validateOwnership(section, authenticatedUserId, isAdmin);

        if (!isAdmin && seat.getSeatStatus() == SeatStatus.DELETED) {
            throw new SeatNotFoundException(seatId);
        }

        String trimmedRow = request.getRowName() != null ? request.getRowName().trim() : null;

        boolean isPhysicalChanged = !seat.getRowName().equals(trimmedRow)
                || !seat.getSeatPosition().equals(request.getSeatPosition());
        boolean isGridChanged = !seat.getGridRow().equals(request.getGridRow())
                || !seat.getGridCol().equals(request.getGridCol());

        if (isPhysicalChanged || isGridChanged) {
            auditoriumRepository.findByIdForUpdate(auditorium.getAuditoriumId());

            if (layoutGuards == null || layoutGuards.isEmpty()) {
                throw new IllegalStateException("TheatreLayoutGuard is required but not configured");
            }
            for (TheatreLayoutGuard guard : layoutGuards) {
                guard.validateCanModifyLayout(auditorium.getAuditoriumId());
            }

            validateGridBounds(auditorium, request.getGridRow(), request.getGridCol());

            Long sectionId = section.getSectionId();
            if (isPhysicalChanged && seatRepository.existsOtherNonDeletedBySectionAndPhysicalPosition(
                    sectionId, trimmedRow, request.getSeatPosition(), seatId)) {
                throw new DuplicateResourceException(String.format(
                        "Seat '%s%d' already exists in section %d",
                        trimmedRow, request.getSeatPosition(), sectionId));
            }

            if (isGridChanged && seatRepository.existsOtherNonDeletedByAuditoriumAndGrid(
                    auditorium.getAuditoriumId(), request.getGridRow(), request.getGridCol(), seatId)) {
                throw new DuplicateResourceException(String.format(
                        "Seat with grid coordinates (row %d, col %d) already exists in auditorium %d",
                        request.getGridRow(), request.getGridCol(), auditorium.getAuditoriumId()));
            }
        }

        seat.setRowName(trimmedRow);
        seat.setSeatPosition(request.getSeatPosition());
        seat.setGridRow(request.getGridRow());
        seat.setGridCol(request.getGridCol());

        Seat updated = seatRepository.save(seat);
        if (isPhysicalChanged || isGridChanged) {
            if (applicationEventPublisher != null) {
                applicationEventPublisher.publishEvent(new TheatreHierarchyStatusChangedEvent(
                        auditorium.getTheatre().getTheatreId(), List.of(auditorium.getAuditoriumId())));
            }
        }
        log.info("Updated seat id: {}", updated.getSeatId());
        return seatMapper.toResponse(updated);
    }

    @Override
    @Transactional
    public void deactivateSeat(Long seatId, Long authenticatedUserId, boolean isAdmin) {
        Seat existing = findSeatById(seatId);
        validateOwnership(existing.getSection(), authenticatedUserId, isAdmin);

        if (!isAdmin && existing.getSeatStatus() == SeatStatus.DELETED) {
            throw new SeatNotFoundException(seatId);
        }
        if (isAdmin && existing.getSeatStatus() == SeatStatus.DELETED) {
            throw new ConflictException("Cannot deactivate a DELETED seat");
        }
        if (existing.getSeatStatus() == SeatStatus.INACTIVE) {
            log.info("Seat {} is already INACTIVE; deactivation is idempotent", seatId);
            return;
        }

        Section section = existing.getSection();
        Auditorium auditorium = section.getAuditorium();
        theatreRepository.findByIdForShare(auditorium.getTheatre().getTheatreId());
        auditoriumRepository.findByIdForUpdate(auditorium.getAuditoriumId());
        sectionRepository.findByIdForUpdate(section.getSectionId());

        Seat seat = seatRepository.findByIdForUpdate(seatId)
                .or(() -> seatRepository.findById(seatId))
                .orElseThrow(() -> new SeatNotFoundException(seatId));

        if (deactivationGuards != null) {
            for (TheatreDeactivationGuard guard : deactivationGuards) {
                guard.validateCanDeactivateSeat(auditorium.getAuditoriumId(), seatId);
            }
        }

        seat.setSeatStatus(SeatStatus.INACTIVE);
        seatRepository.save(seat);
        seatRepository.flush();

        if (inventorySyncHandlers != null) {
            for (TheatreInventorySyncHandler handler : inventorySyncHandlers) {
                handler.onSeatDeactivated(auditorium.getAuditoriumId(), seatId);
            }
        }

        if (applicationEventPublisher != null) {
            applicationEventPublisher.publishEvent(new TheatreHierarchyStatusChangedEvent(
                    auditorium.getTheatre().getTheatreId(), List.of(auditorium.getAuditoriumId())));
        }
        log.info("Deactivated seat id: {}", seatId);
    }

    @Override
    @Transactional
    public void deleteSeat(Long seatId, Long authenticatedUserId, boolean isAdmin) {
        if (!isAdmin) {
            throw new TheatreAccessDeniedException("Only administrators can delete seats");
        }
        Seat existing = findSeatById(seatId);
        validateOwnership(existing.getSection(), authenticatedUserId, isAdmin);

        if (existing.getSeatStatus() == SeatStatus.DELETED) {
            log.info("Seat {} is already DELETED; deletion is idempotent for admin", seatId);
            return;
        }

        Section section = existing.getSection();
        Auditorium auditorium = section.getAuditorium();
        theatreRepository.findByIdForShare(auditorium.getTheatre().getTheatreId());
        auditoriumRepository.findByIdForUpdate(auditorium.getAuditoriumId());
        sectionRepository.findByIdForUpdate(section.getSectionId());

        Seat seat = seatRepository.findByIdForUpdate(seatId)
                .or(() -> seatRepository.findById(seatId))
                .orElseThrow(() -> new SeatNotFoundException(seatId));

        if (deactivationGuards != null) {
            for (TheatreDeactivationGuard guard : deactivationGuards) {
                guard.validateCanDeleteSeat(auditorium.getAuditoriumId(), seatId);
            }
        }

        seat.setSeatStatus(SeatStatus.DELETED);
        seatRepository.save(seat);

        if (applicationEventPublisher != null) {
            applicationEventPublisher.publishEvent(new TheatreHierarchyStatusChangedEvent(
                    auditorium.getTheatre().getTheatreId(), List.of(auditorium.getAuditoriumId())));
        }
        log.info("Soft-deleted seat id: {}", seatId);
    }

    @Override
    @Transactional
    public SeatResponse lockSeatForShare(Long seatId) {
        Seat seat = seatRepository.findByIdForShare(seatId)
                .or(() -> seatRepository.findById(seatId))
                .orElseThrow(() -> new SeatNotFoundException(seatId));
        refreshIfPresent(seat);
        if (seat.getSeatStatus() != SeatStatus.ACTIVE) {
            throw new ConflictException("Seat " + seatId + " is " + seat.getSeatStatus());
        }
        return seatMapper.toResponse(seat);
    }

    @Override
    @Transactional
    public SeatResponse reactivateSeat(Long seatId, Long authenticatedUserId, boolean isAdmin) {
        Seat existing = findSeatById(seatId);

        if (!isAdmin && existing.getSeatStatus() == SeatStatus.DELETED) {
            throw new SeatNotFoundException(seatId);
        }

        validateOwnership(existing.getSection(), authenticatedUserId, isAdmin);

        if (existing.getSeatStatus() == SeatStatus.DELETED) {
            throw new ConflictException("Cannot reactivate a DELETED seat; use the restore endpoint instead");
        }
        if (existing.getSeatStatus() == SeatStatus.ACTIVE) {
            log.info("Seat {} is already ACTIVE; reactivation is idempotent", seatId);
            return seatMapper.toResponse(existing);
        }

        Section section = existing.getSection();
        Auditorium parentAudi = section.getAuditorium();
        Theatre parentTheatre = parentAudi.getTheatre();
        Long ownerUserId = parentTheatre.getOwnerUserId();

        UserResponse owner = userService.lockUserForShare(ownerUserId);
        if (owner.getRole() != UserRole.HOST || owner.getAccountStatus() != UserAccountStatus.ACTIVE) {
            throw new ConflictException("Cannot reactivate seat: owner " + ownerUserId + " is not an active host");
        }

        Theatre theatre = theatreRepository.findByIdForShare(parentTheatre.getTheatreId())
                .or(() -> theatreRepository.findById(parentTheatre.getTheatreId()))
                .orElseThrow(() -> new TheatreNotFoundException(parentTheatre.getTheatreId()));
        if (theatre.getTheatreStatus() != TheatreStatus.ACTIVE) {
            throw new ConflictException("Cannot reactivate seat: parent theatre is " + theatre.getTheatreStatus());
        }

        Auditorium auditorium = auditoriumRepository.findByIdForUpdate(parentAudi.getAuditoriumId())
                .or(() -> auditoriumRepository.findById(parentAudi.getAuditoriumId()))
                .orElseThrow(() -> new AuditoriumNotFoundException(parentAudi.getAuditoriumId()));
        if (auditorium.getAuditoriumStatus() != AuditoriumStatus.ACTIVE) {
            throw new ConflictException("Cannot reactivate seat: parent auditorium is " + auditorium.getAuditoriumStatus());
        }

        Section sec = sectionRepository.findByIdForShare(section.getSectionId())
                .or(() -> sectionRepository.findById(section.getSectionId()))
                .orElseThrow(() -> new SectionNotFoundException(section.getSectionId()));
        if (sec.getSectionStatus() != SectionStatus.ACTIVE) {
            throw new ConflictException("Cannot reactivate seat: parent section is " + sec.getSectionStatus());
        }

        Seat seat = seatRepository.findByIdForUpdate(seatId)
                .or(() -> seatRepository.findById(seatId))
                .orElseThrow(() -> new SeatNotFoundException(seatId));

        seat.setSeatStatus(SeatStatus.ACTIVE);
        Seat saved = seatRepository.save(seat);
        seatRepository.flush();

        if (inventorySyncHandlers != null) {
            for (TheatreInventorySyncHandler handler : inventorySyncHandlers) {
                handler.onSeatReactivated(auditorium.getAuditoriumId(), seatId);
            }
        }

        if (applicationEventPublisher != null) {
            applicationEventPublisher.publishEvent(new TheatreHierarchyStatusChangedEvent(
                    parentTheatre.getTheatreId(), List.of(parentAudi.getAuditoriumId())));
        }
        log.info("User {} (admin={}) reactivated seat id: {}", authenticatedUserId, isAdmin, seatId);
        return seatMapper.toResponse(saved);
    }

    @Override
    @Transactional
    public SeatResponse reactivateSeat(Long seatId, Long adminUserId) {
        return reactivateSeat(seatId, adminUserId, true);
    }

    @Override
    @Transactional
    public SeatResponse restoreSeat(Long seatId, Long authenticatedAdminId) {
        Seat existing = findSeatById(seatId);

        if (existing.getSeatStatus() != SeatStatus.DELETED) {
            throw new ConflictException("Cannot restore a seat that is not DELETED");
        }

        Section section = existing.getSection();
        Auditorium parentAudi = section.getAuditorium();
        Theatre parentTheatre = parentAudi.getTheatre();
        Long ownerUserId = parentTheatre.getOwnerUserId();

        UserResponse owner = userService.lockUserForShare(ownerUserId);
        if (owner.getRole() != UserRole.HOST || owner.getAccountStatus() != UserAccountStatus.ACTIVE) {
            throw new ConflictException("Cannot restore seat: owner " + ownerUserId + " is not an active host");
        }

        Theatre theatre = theatreRepository.findByIdForShare(parentTheatre.getTheatreId())
                .or(() -> theatreRepository.findById(parentTheatre.getTheatreId()))
                .orElseThrow(() -> new TheatreNotFoundException(parentTheatre.getTheatreId()));
        if (theatre.getTheatreStatus() != TheatreStatus.ACTIVE) {
            throw new ConflictException("Cannot restore seat: parent theatre is " + theatre.getTheatreStatus());
        }

        Auditorium auditorium = auditoriumRepository.findByIdForUpdate(parentAudi.getAuditoriumId())
                .or(() -> auditoriumRepository.findById(parentAudi.getAuditoriumId()))
                .orElseThrow(() -> new AuditoriumNotFoundException(parentAudi.getAuditoriumId()));
        if (auditorium.getAuditoriumStatus() != AuditoriumStatus.ACTIVE) {
            throw new ConflictException("Cannot restore seat: parent auditorium is " + auditorium.getAuditoriumStatus());
        }

        if (layoutGuards == null || layoutGuards.isEmpty()) {
            throw new IllegalStateException("TheatreLayoutGuard is required but not configured");
        }
        for (TheatreLayoutGuard guard : layoutGuards) {
            guard.validateCanModifyLayout(parentAudi.getAuditoriumId());
        }

        Section sec = sectionRepository.findByIdForShare(section.getSectionId())
                .or(() -> sectionRepository.findById(section.getSectionId()))
                .orElseThrow(() -> new SectionNotFoundException(section.getSectionId()));
        if (sec.getSectionStatus() != SectionStatus.ACTIVE) {
            throw new ConflictException("Cannot restore seat: parent section is " + sec.getSectionStatus());
        }

        if (seatRepository.existsOtherNonDeletedByAuditoriumAndGrid(
                parentAudi.getAuditoriumId(), existing.getGridRow(), existing.getGridCol(), seatId)) {
            throw new DuplicateResourceException(String.format(
                    "Cannot restore seat: grid coordinates (row %d, col %d) are already used by another active seat in auditorium %d",
                    existing.getGridRow(), existing.getGridCol(), parentAudi.getAuditoriumId()));
        }

        if (seatRepository.existsOtherNonDeletedBySectionAndPhysicalPosition(
                section.getSectionId(), existing.getRowName(), existing.getSeatPosition(), seatId)) {
            throw new DuplicateResourceException(String.format(
                    "Cannot restore seat: physical seat '%s%d' already exists in section %d",
                    existing.getRowName(), existing.getSeatPosition(), section.getSectionId()));
        }

        Seat seat = seatRepository.findByIdForUpdate(seatId)
                .or(() -> seatRepository.findById(seatId))
                .orElseThrow(() -> new SeatNotFoundException(seatId));

        seat.setSeatStatus(SeatStatus.ACTIVE);
        Seat saved = seatRepository.save(seat);
        if (applicationEventPublisher != null) {
            applicationEventPublisher.publishEvent(new TheatreHierarchyStatusChangedEvent(
                    parentTheatre.getTheatreId(), List.of(parentAudi.getAuditoriumId())));
        }
        log.info("Admin {} restored seat id: {}", authenticatedAdminId, seatId);
        return seatMapper.toResponse(saved);
    }

    private Seat findSeatById(Long seatId) {
        return seatRepository.findById(seatId)
                .or(() -> seatRepository.findByIdForUpdate(seatId))
                .orElseThrow(() -> new SeatNotFoundException(seatId));
    }

    private Section findSectionById(Long sectionId) {
        return sectionRepository.findById(sectionId)
                .or(() -> sectionRepository.findByIdForUpdate(sectionId))
                .orElseThrow(() -> new SectionNotFoundException(sectionId));
    }

    private void validateOwnership(Section section, Long authenticatedUserId, boolean isAdmin) {
        if (!isAdmin && section.getAuditorium() != null && section.getAuditorium().getTheatre() != null) {
            Long ownerId = section.getAuditorium().getTheatre().getOwnerUserId();
            if (ownerId != null && !ownerId.equals(authenticatedUserId)) {
                throw new TheatreAccessDeniedException(String.format(
                        "User %d does not have ownership permission for section %d",
                        authenticatedUserId, section.getSectionId()));
            }
        }
    }

    private void validateGridBounds(Auditorium auditorium, Integer gridRow, Integer gridCol) {
        if (auditorium.getRows() != null && gridRow >= auditorium.getRows()) {
            throw new IllegalArgumentException(String.format(
                    "gridRow %d is out of bounds for auditorium grid of %d rows (0-indexed)",
                    gridRow, auditorium.getRows()));
        }
        if (auditorium.getColumns() != null && gridCol >= auditorium.getColumns()) {
            throw new IllegalArgumentException(String.format(
                    "gridCol %d is out of bounds for auditorium grid of %d columns (0-indexed)",
                    gridCol, auditorium.getColumns()));
        }
    }
}
