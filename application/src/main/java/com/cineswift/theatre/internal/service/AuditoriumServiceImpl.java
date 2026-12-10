package com.cineswift.theatre.internal.service;

import com.cineswift.common.exception.ConflictException;
import com.cineswift.theatre.api.dto.AuditoriumResponse;
import com.cineswift.theatre.api.dto.CreateAuditoriumRequest;
import com.cineswift.theatre.api.dto.UpdateAuditoriumRequest;
import com.cineswift.theatre.api.event.TheatreHierarchyStatusChangedEvent;
import com.cineswift.theatre.api.exception.AuditoriumNotFoundException;
import com.cineswift.theatre.api.exception.DuplicateResourceException;
import com.cineswift.theatre.api.exception.TheatreAccessDeniedException;
import com.cineswift.theatre.api.exception.TheatreNotFoundException;
import com.cineswift.theatre.api.model.AuditoriumStatus;
import com.cineswift.theatre.api.model.SeatStatus;
import com.cineswift.theatre.api.model.SectionStatus;
import com.cineswift.theatre.api.model.TheatreStatus;
import com.cineswift.theatre.api.service.AuditoriumService;
import com.cineswift.theatre.api.spi.TheatreDeactivationGuard;
import com.cineswift.theatre.internal.mapper.AuditoriumMapper;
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
public class AuditoriumServiceImpl implements AuditoriumService {

    private final AuditoriumRepository auditoriumRepository;
    private final TheatreRepository theatreRepository;
    private final SectionRepository sectionRepository;
    private final SeatRepository seatRepository;
    private final AuditoriumMapper auditoriumMapper;
    private final UserService userService;
    private final List<TheatreDeactivationGuard> deactivationGuards;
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
    public AuditoriumResponse createAuditorium(Long theatreId, CreateAuditoriumRequest request, Long authenticatedUserId, boolean isAdmin) {
        // Deterministic Lock Order: User (SHARE) -> Theatre (SHARE)
        Theatre existing = findTheatreById(theatreId);
        Long ownerUserId = existing.getOwnerUserId();
        validateOwnership(existing, authenticatedUserId, isAdmin);

        UserResponse owner = userService.lockUserForShare(ownerUserId);
        if (owner.getRole() != UserRole.HOST || owner.getAccountStatus() != UserAccountStatus.ACTIVE) {
            throw new ConflictException("Cannot create auditorium: owner " + ownerUserId + " is not an active host");
        }

        Theatre theatre = theatreRepository.findByIdForShare(theatreId)
                .or(() -> theatreRepository.findById(theatreId))
                .orElseThrow(() -> new TheatreNotFoundException(theatreId));
        refreshIfPresent(theatre);

        if (!theatre.getOwnerUserId().equals(ownerUserId)) {
            throw new ConflictException("Theatre owner was modified concurrently");
        }
        if (theatre.getTheatreStatus() != TheatreStatus.ACTIVE) {
            throw new ConflictException("Cannot create auditorium: parent theatre " + theatreId + " is " + theatre.getTheatreStatus());
        }

        if (auditoriumRepository.existsByTheatreTheatreIdAndAuditoriumName(theatreId, request.getAuditoriumName())) {
            throw new DuplicateResourceException(String.format(
                    "Auditorium with name '%s' already exists in theatre %d", request.getAuditoriumName(), theatreId));
        }

        Auditorium auditorium = Auditorium.builder()
                .theatre(theatre)
                .auditoriumName(request.getAuditoriumName())
                .rows(request.getRows())
                .columns(request.getColumns())
                .auditoriumStatus(AuditoriumStatus.ACTIVE)
                .build();

        Auditorium saved = auditoriumRepository.save(auditorium);
        log.info("Created auditorium id: {} in theatre id: {}", saved.getAuditoriumId(), theatreId);
        return auditoriumMapper.toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public AuditoriumResponse getAuditorium(Long auditoriumId) {
        Auditorium auditorium = findAuditoriumById(auditoriumId);
        return auditoriumMapper.toResponse(auditorium);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AuditoriumResponse> getAuditoriumsByTheatre(Long theatreId) {
        if (!theatreRepository.existsById(theatreId)) {
            throw new TheatreNotFoundException(theatreId);
        }
        List<Auditorium> auditoriums = auditoriumRepository.findByTheatreTheatreIdOrderByAuditoriumIdAsc(theatreId);
        return auditoriumMapper.toResponseList(auditoriums);
    }

    @Override
    @Transactional
    public AuditoriumResponse updateAuditorium(Long auditoriumId, UpdateAuditoriumRequest request, Long authenticatedUserId, boolean isAdmin) {
        Auditorium auditorium = findAuditoriumById(auditoriumId);
        validateOwnership(auditorium.getTheatre(), authenticatedUserId, isAdmin);

        if (!isAdmin && auditorium.getAuditoriumStatus() == AuditoriumStatus.DELETED) {
            throw new AuditoriumNotFoundException(auditoriumId);
        }

        Long theatreId = auditorium.getTheatre().getTheatreId();
        if (!auditorium.getAuditoriumName().equalsIgnoreCase(request.getAuditoriumName())
                && auditoriumRepository.existsByTheatreTheatreIdAndAuditoriumName(theatreId, request.getAuditoriumName())) {
            throw new DuplicateResourceException(String.format(
                    "Auditorium with name '%s' already exists in theatre %d", request.getAuditoriumName(), theatreId));
        }

        if (seatRepository.existsBySectionAuditoriumAuditoriumIdAndGridRowGreaterThanEqual(auditoriumId, request.getRows())
                || seatRepository.existsBySectionAuditoriumAuditoriumIdAndGridColGreaterThanEqual(auditoriumId, request.getColumns())) {
            throw new ConflictException(String.format(
                    "Cannot shrink auditorium %d to %dx%d: existing seats exceed new boundaries",
                    auditoriumId, request.getRows(), request.getColumns()));
        }

        auditorium.setAuditoriumName(request.getAuditoriumName());
        auditorium.setRows(request.getRows());
        auditorium.setColumns(request.getColumns());

        Auditorium updated = auditoriumRepository.save(auditorium);
        log.info("Updated auditorium id: {}", updated.getAuditoriumId());
        return auditoriumMapper.toResponse(updated);
    }

    @Override
    @Transactional
    public void deactivateAuditorium(Long auditoriumId, Long authenticatedUserId, boolean isAdmin) {
        Auditorium existing = findAuditoriumById(auditoriumId);
        validateOwnership(existing.getTheatre(), authenticatedUserId, isAdmin);

        if (!isAdmin && existing.getAuditoriumStatus() == AuditoriumStatus.DELETED) {
            throw new AuditoriumNotFoundException(auditoriumId);
        }
        if (isAdmin && existing.getAuditoriumStatus() == AuditoriumStatus.DELETED) {
            throw new ConflictException("Cannot deactivate a DELETED auditorium");
        }
        if (existing.getAuditoriumStatus() == AuditoriumStatus.INACTIVE) {
            log.info("Auditorium {} is already INACTIVE; deactivation is idempotent", auditoriumId);
            return;
        }

        // Lock order: Theatre (SHARE) -> Auditorium (UPDATE) -> Sections (UPDATE) -> Seats (UPDATE)
        theatreRepository.findByIdForShare(existing.getTheatre().getTheatreId());
        Auditorium auditorium = auditoriumRepository.findByIdForUpdate(auditoriumId)
                .or(() -> auditoriumRepository.findById(auditoriumId))
                .orElseThrow(() -> new AuditoriumNotFoundException(auditoriumId));

        List<Section> sections = sectionRepository.findByAuditoriumAuditoriumIdOrderBySectionIdAscForUpdate(auditoriumId);
        List<Seat> seats = seatRepository.findBySectionAuditoriumAuditoriumIdOrderBySeatIdAscForUpdate(auditoriumId);

        if (deactivationGuards != null) {
            for (TheatreDeactivationGuard guard : deactivationGuards) {
                guard.validateCanDeactivateAuditorium(auditoriumId);
            }
        }

        auditorium.setAuditoriumStatus(AuditoriumStatus.INACTIVE);
        for (Section section : sections) {
            if (section.getSectionStatus() == SectionStatus.ACTIVE) {
                section.setSectionStatus(SectionStatus.INACTIVE);
            }
        }
        for (Seat seat : seats) {
            if (seat.getSeatStatus() == SeatStatus.ACTIVE) {
                seat.setSeatStatus(SeatStatus.INACTIVE);
            }
        }

        if (!seats.isEmpty()) {
            seatRepository.saveAll(seats);
        }
        if (!sections.isEmpty()) {
            sectionRepository.saveAll(sections);
        }
        auditoriumRepository.save(auditorium);

        if (applicationEventPublisher != null) {
            applicationEventPublisher.publishEvent(new TheatreHierarchyStatusChangedEvent(existing.getTheatre().getTheatreId(), List.of(auditoriumId)));
        }
        log.info("Deactivated auditorium id: {} and cascaded INACTIVE to active sections/seats", auditoriumId);
    }

    @Override
    @Transactional
    public void deleteAuditorium(Long auditoriumId, Long authenticatedUserId, boolean isAdmin) {
        Auditorium existing = findAuditoriumById(auditoriumId);
        validateOwnership(existing.getTheatre(), authenticatedUserId, isAdmin);

        if (existing.getAuditoriumStatus() == AuditoriumStatus.DELETED) {
            if (!isAdmin) {
                throw new AuditoriumNotFoundException(auditoriumId);
            }
            log.info("Auditorium {} is already DELETED; deletion is idempotent for admin", auditoriumId);
            return;
        }

        // Lock order: Theatre (SHARE) -> Auditorium (UPDATE) -> Sections (UPDATE) -> Seats (UPDATE)
        theatreRepository.findByIdForShare(existing.getTheatre().getTheatreId());
        Auditorium auditorium = auditoriumRepository.findByIdForUpdate(auditoriumId)
                .or(() -> auditoriumRepository.findById(auditoriumId))
                .orElseThrow(() -> new AuditoriumNotFoundException(auditoriumId));

        List<Section> sections = sectionRepository.findByAuditoriumAuditoriumIdOrderBySectionIdAscForUpdate(auditoriumId);
        List<Seat> seats = seatRepository.findBySectionAuditoriumAuditoriumIdOrderBySeatIdAscForUpdate(auditoriumId);

        if (deactivationGuards != null) {
            for (TheatreDeactivationGuard guard : deactivationGuards) {
                guard.validateCanDeleteAuditorium(auditoriumId);
            }
        }

        auditorium.setAuditoriumStatus(AuditoriumStatus.DELETED);
        for (Section section : sections) {
            section.setSectionStatus(SectionStatus.DELETED);
        }
        for (Seat seat : seats) {
            seat.setSeatStatus(SeatStatus.DELETED);
        }

        if (!seats.isEmpty()) {
            seatRepository.saveAll(seats);
        }
        if (!sections.isEmpty()) {
            sectionRepository.saveAll(sections);
        }
        auditoriumRepository.save(auditorium);

        if (applicationEventPublisher != null) {
            applicationEventPublisher.publishEvent(new TheatreHierarchyStatusChangedEvent(existing.getTheatre().getTheatreId(), List.of(auditoriumId)));
        }
        log.info("Soft-deleted auditorium id: {} and cascaded DELETED to sections/seats", auditoriumId);
    }

    @Override
    @Transactional
    public AuditoriumResponse lockAuditoriumForScheduling(Long auditoriumId) {
        Auditorium auditorium = auditoriumRepository.findByIdForUpdate(auditoriumId)
                .or(() -> auditoriumRepository.findById(auditoriumId))
                .orElseThrow(() -> new AuditoriumNotFoundException(auditoriumId));
        refreshIfPresent(auditorium);
        if (auditorium.getAuditoriumStatus() != AuditoriumStatus.ACTIVE) {
            throw new ConflictException("Auditorium " + auditoriumId + " is " + auditorium.getAuditoriumStatus());
        }
        return auditoriumMapper.toResponse(auditorium);
    }

    @Override
    @Transactional
    public AuditoriumResponse lockAuditoriumForShare(Long auditoriumId) {
        Auditorium auditorium = auditoriumRepository.findByIdForShare(auditoriumId)
                .or(() -> auditoriumRepository.findById(auditoriumId))
                .orElseThrow(() -> new AuditoriumNotFoundException(auditoriumId));
        refreshIfPresent(auditorium);
        if (auditorium.getAuditoriumStatus() != AuditoriumStatus.ACTIVE) {
            throw new ConflictException("Auditorium " + auditoriumId + " is " + auditorium.getAuditoriumStatus());
        }
        return auditoriumMapper.toResponse(auditorium);
    }

    @Override
    @Transactional
    public AuditoriumResponse reactivateAuditorium(Long auditoriumId, Long authenticatedUserId, boolean isAdmin) {
        Auditorium existing = findAuditoriumById(auditoriumId);
        validateOwnership(existing.getTheatre(), authenticatedUserId, isAdmin);

        if (!isAdmin && existing.getAuditoriumStatus() == AuditoriumStatus.DELETED) {
            throw new AuditoriumNotFoundException(auditoriumId);
        }

        Theatre parentTheatre = existing.getTheatre();
        Long ownerUserId = parentTheatre.getOwnerUserId();

        UserResponse owner = userService.lockUserForShare(ownerUserId);
        if (owner.getRole() != UserRole.HOST || owner.getAccountStatus() != UserAccountStatus.ACTIVE) {
            throw new ConflictException("Cannot reactivate auditorium: owner " + ownerUserId + " is not an active host");
        }

        Theatre theatre = theatreRepository.findByIdForShare(parentTheatre.getTheatreId())
                .or(() -> theatreRepository.findById(parentTheatre.getTheatreId()))
                .orElseThrow(() -> new TheatreNotFoundException(parentTheatre.getTheatreId()));
        if (theatre.getTheatreStatus() != TheatreStatus.ACTIVE) {
            throw new ConflictException("Cannot reactivate auditorium: parent theatre " + theatre.getTheatreId() + " is " + theatre.getTheatreStatus());
        }

        Auditorium auditorium = auditoriumRepository.findByIdForUpdate(auditoriumId)
                .or(() -> auditoriumRepository.findById(auditoriumId))
                .orElseThrow(() -> new AuditoriumNotFoundException(auditoriumId));

        auditorium.setAuditoriumStatus(AuditoriumStatus.ACTIVE);
        Auditorium saved = auditoriumRepository.save(auditorium);
        if (applicationEventPublisher != null) {
            applicationEventPublisher.publishEvent(new TheatreHierarchyStatusChangedEvent(parentTheatre.getTheatreId(), List.of(auditoriumId)));
        }
        log.info("User {} reactivated auditorium id: {}", authenticatedUserId, auditoriumId);
        return auditoriumMapper.toResponse(saved);
    }

    @Override
    @Transactional
    public AuditoriumResponse reactivateAuditorium(Long auditoriumId, Long adminUserId) {
        return reactivateAuditorium(auditoriumId, adminUserId, true);
    }

    @Override
    @Transactional
    public AuditoriumResponse restoreAuditorium(Long auditoriumId, Long authenticatedAdminId) {
        Auditorium existing = findAuditoriumById(auditoriumId);
        Theatre parentTheatre = existing.getTheatre();
        Long ownerUserId = parentTheatre.getOwnerUserId();

        UserResponse owner = userService.lockUserForShare(ownerUserId);
        if (owner.getRole() != UserRole.HOST || owner.getAccountStatus() != UserAccountStatus.ACTIVE) {
            throw new ConflictException("Cannot restore auditorium: owner " + ownerUserId + " is not an active host");
        }

        Theatre theatre = theatreRepository.findByIdForShare(parentTheatre.getTheatreId())
                .or(() -> theatreRepository.findById(parentTheatre.getTheatreId()))
                .orElseThrow(() -> new TheatreNotFoundException(parentTheatre.getTheatreId()));
        if (theatre.getTheatreStatus() != TheatreStatus.ACTIVE) {
            throw new ConflictException("Cannot restore auditorium: parent theatre " + theatre.getTheatreId() + " is " + theatre.getTheatreStatus());
        }

        Auditorium auditorium = auditoriumRepository.findByIdForUpdate(auditoriumId)
                .or(() -> auditoriumRepository.findById(auditoriumId))
                .orElseThrow(() -> new AuditoriumNotFoundException(auditoriumId));

        auditorium.setAuditoriumStatus(AuditoriumStatus.ACTIVE);
        Auditorium saved = auditoriumRepository.save(auditorium);
        if (applicationEventPublisher != null) {
            applicationEventPublisher.publishEvent(new TheatreHierarchyStatusChangedEvent(parentTheatre.getTheatreId(), List.of(auditoriumId)));
        }
        log.info("Admin {} restored auditorium id: {}", authenticatedAdminId, auditoriumId);
        return auditoriumMapper.toResponse(saved);
    }

    private Auditorium findAuditoriumById(Long auditoriumId) {
        return auditoriumRepository.findById(auditoriumId)
                .or(() -> auditoriumRepository.findByIdForUpdate(auditoriumId))
                .orElseThrow(() -> new AuditoriumNotFoundException(auditoriumId));
    }

    private void validateOwnership(Theatre theatre, Long authenticatedUserId, boolean isAdmin) {
        if (!isAdmin && !theatre.getOwnerUserId().equals(authenticatedUserId)) {
            throw new TheatreAccessDeniedException(String.format(
                    "User %d does not have ownership permission for theatre %d",
                    authenticatedUserId, theatre.getTheatreId()));
        }
    }

    private Theatre findTheatreById(Long theatreId) {
        return theatreRepository.findById(theatreId)
                .or(() -> theatreRepository.findByIdForUpdate(theatreId))
                .orElseThrow(() -> new TheatreNotFoundException(theatreId));
    }
}
