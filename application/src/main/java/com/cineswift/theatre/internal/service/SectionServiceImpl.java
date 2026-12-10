package com.cineswift.theatre.internal.service;

import com.cineswift.common.exception.ConflictException;
import com.cineswift.theatre.api.dto.CreateSectionRequest;
import com.cineswift.theatre.api.dto.SectionResponse;
import com.cineswift.theatre.api.dto.UpdateSectionRequest;
import com.cineswift.theatre.api.event.TheatreHierarchyStatusChangedEvent;
import com.cineswift.theatre.api.exception.AuditoriumNotFoundException;
import com.cineswift.theatre.api.exception.DuplicateResourceException;
import com.cineswift.theatre.api.exception.SectionNotFoundException;
import com.cineswift.theatre.api.exception.TheatreAccessDeniedException;
import com.cineswift.theatre.api.exception.TheatreNotFoundException;
import com.cineswift.theatre.api.model.AuditoriumStatus;
import com.cineswift.theatre.api.model.SeatStatus;
import com.cineswift.theatre.api.model.SectionStatus;
import com.cineswift.theatre.api.model.TheatreStatus;
import com.cineswift.theatre.api.service.SectionService;
import com.cineswift.theatre.api.spi.TheatreDeactivationGuard;
import com.cineswift.theatre.api.spi.TheatreInventorySyncHandler;
import com.cineswift.theatre.api.spi.TheatreLayoutGuard;
import com.cineswift.theatre.internal.mapper.SectionMapper;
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
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Slf4j
public class SectionServiceImpl implements SectionService {

    private final SectionRepository sectionRepository;
    private final AuditoriumRepository auditoriumRepository;
    private final TheatreRepository theatreRepository;
    private final SeatRepository seatRepository;
    private final SectionMapper sectionMapper;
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

    private void validateLayoutCanBeModified(Long auditoriumId) {
        if (layoutGuards == null || layoutGuards.isEmpty()) {
            throw new IllegalStateException("Security/Integrity failure: No TheatreLayoutGuard registered to validate physical layout freeze");
        }
        for (TheatreLayoutGuard guard : layoutGuards) {
            guard.validateCanModifyLayout(auditoriumId);
        }
    }

    @Override
    @Transactional
    public SectionResponse createSection(Long auditoriumId, CreateSectionRequest request, Long authenticatedUserId, boolean isAdmin) {
        // Deterministic Lock Order: User (SHARE) -> Theatre (SHARE) -> Auditorium (PESSIMISTIC_WRITE)
        Auditorium existing = findAuditoriumById(auditoriumId);
        Theatre parentTheatre = existing.getTheatre();
        Long ownerUserId = parentTheatre.getOwnerUserId();
        validateOwnership(existing, authenticatedUserId, isAdmin);

        UserResponse owner = userService.lockUserForShare(ownerUserId);
        if (owner.getRole() != UserRole.HOST || owner.getAccountStatus() != UserAccountStatus.ACTIVE) {
            throw new ConflictException("Cannot create section: owner " + ownerUserId + " is not an active host");
        }

        Theatre theatre = theatreRepository.findByIdForShare(parentTheatre.getTheatreId())
                .or(() -> theatreRepository.findById(parentTheatre.getTheatreId()))
                .orElseThrow(() -> new TheatreNotFoundException(parentTheatre.getTheatreId()));
        refreshIfPresent(theatre);

        if (!theatre.getOwnerUserId().equals(ownerUserId)) {
            throw new ConflictException("Theatre owner was modified concurrently");
        }
        if (theatre.getTheatreStatus() != TheatreStatus.ACTIVE) {
            throw new ConflictException("Cannot create section: parent theatre " + theatre.getTheatreId() + " is " + theatre.getTheatreStatus());
        }

        Auditorium auditorium = auditoriumRepository.findByIdForUpdate(auditoriumId)
                .or(() -> auditoriumRepository.findById(auditoriumId))
                .orElseThrow(() -> new AuditoriumNotFoundException(auditoriumId));
        refreshIfPresent(auditorium);

        if (auditorium.getAuditoriumStatus() != AuditoriumStatus.ACTIVE) {
            throw new ConflictException("Cannot create section: parent auditorium " + auditoriumId + " is " + auditorium.getAuditoriumStatus());
        }

        // Option A Layout Freeze validation under Auditorium PESSIMISTIC_WRITE lock
        validateLayoutCanBeModified(auditoriumId);

        String normalizedName = request.getSectionName() != null ? request.getSectionName().trim().toUpperCase(Locale.ROOT) : null;
        if (sectionRepository.existsByAuditoriumAuditoriumIdAndSectionName(auditoriumId, normalizedName)) {
            throw new DuplicateResourceException(String.format(
                    "Section with name '%s' already exists in auditorium %d", normalizedName, auditoriumId));
        }

        Section section = Section.builder()
                .auditorium(auditorium)
                .sectionName(normalizedName)
                .sectionStatus(SectionStatus.ACTIVE)
                .build();

        Section saved = sectionRepository.save(section);
        log.info("Created section id: {} in auditorium id: {}", saved.getSectionId(), auditoriumId);
        return sectionMapper.toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public SectionResponse getSection(Long sectionId) {
        Section section = findSectionById(sectionId);
        return sectionMapper.toResponse(section);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SectionResponse> getSectionsByAuditorium(Long auditoriumId) {
        if (!auditoriumRepository.existsById(auditoriumId)) {
            throw new AuditoriumNotFoundException(auditoriumId);
        }
        List<Section> sections = sectionRepository.findByAuditoriumAuditoriumIdOrderBySectionIdAsc(auditoriumId);
        return sectionMapper.toResponseList(sections);
    }

    @Override
    @Transactional
    public SectionResponse updateSection(Long sectionId, UpdateSectionRequest request, Long authenticatedUserId, boolean isAdmin) {
        Section existing = findSectionById(sectionId);
        validateOwnership(existing.getAuditorium(), authenticatedUserId, isAdmin);

        if (!isAdmin && existing.getSectionStatus() == SectionStatus.DELETED) {
            throw new SectionNotFoundException(sectionId);
        }

        Auditorium parentAudi = existing.getAuditorium();
        Theatre parentTheatre = parentAudi.getTheatre();
        Long ownerUserId = parentTheatre.getOwnerUserId();

        userService.lockUserForShare(ownerUserId);
        theatreRepository.findByIdForShare(parentTheatre.getTheatreId());
        auditoriumRepository.findByIdForShare(parentAudi.getAuditoriumId());

        Section section = sectionRepository.findByIdForUpdate(sectionId)
                .or(() -> sectionRepository.findById(sectionId))
                .orElseThrow(() -> new SectionNotFoundException(sectionId));

        Long auditoriumId = section.getAuditorium().getAuditoriumId();
        String normalizedName = request.getSectionName() != null ? request.getSectionName().trim().toUpperCase(Locale.ROOT) : null;
        if (!section.getSectionName().equals(normalizedName)
                && sectionRepository.existsByAuditoriumAuditoriumIdAndSectionName(auditoriumId, normalizedName)) {
            throw new DuplicateResourceException(String.format(
                    "Section with name '%s' already exists in auditorium %d", normalizedName, auditoriumId));
        }

        section.setSectionName(normalizedName);
        Section updated = sectionRepository.save(section);

        if (applicationEventPublisher != null) {
            applicationEventPublisher.publishEvent(new TheatreHierarchyStatusChangedEvent(parentTheatre.getTheatreId(), List.of(parentAudi.getAuditoriumId())));
        }
        log.info("Updated section id: {}", updated.getSectionId());
        return sectionMapper.toResponse(updated);
    }

    @Override
    @Transactional
    public void deactivateSection(Long sectionId, Long authenticatedUserId, boolean isAdmin) {
        Section existing = findSectionById(sectionId);
        validateOwnership(existing.getAuditorium(), authenticatedUserId, isAdmin);

        if (!isAdmin && existing.getSectionStatus() == SectionStatus.DELETED) {
            throw new SectionNotFoundException(sectionId);
        }
        if (isAdmin && existing.getSectionStatus() == SectionStatus.DELETED) {
            throw new ConflictException("Cannot deactivate a DELETED section");
        }
        if (existing.getSectionStatus() == SectionStatus.INACTIVE) {
            log.info("Section {} is already INACTIVE; deactivation is idempotent", sectionId);
            return;
        }

        Auditorium parentAudi = existing.getAuditorium();
        Theatre parentTheatre = parentAudi.getTheatre();
        Long ownerUserId = parentTheatre.getOwnerUserId();

        // Deterministic Lock Order: User (SHARE) -> Theatre (SHARE) -> Auditorium (PESSIMISTIC_WRITE) -> Section (PESSIMISTIC_WRITE) -> Seats (PESSIMISTIC_WRITE)
        userService.lockUserForShare(ownerUserId);
        theatreRepository.findByIdForShare(parentTheatre.getTheatreId());

        Auditorium auditorium = auditoriumRepository.findByIdForUpdate(parentAudi.getAuditoriumId())
                .or(() -> auditoriumRepository.findById(parentAudi.getAuditoriumId()))
                .orElseThrow(() -> new AuditoriumNotFoundException(parentAudi.getAuditoriumId()));

        Section section = sectionRepository.findByIdForUpdate(sectionId)
                .or(() -> sectionRepository.findById(sectionId))
                .orElseThrow(() -> new SectionNotFoundException(sectionId));

        if (section.getSectionStatus() == SectionStatus.INACTIVE) {
            return;
        }

        List<Seat> seats = seatRepository.findBySectionSectionIdOrderBySeatIdAscForUpdate(sectionId);
        List<Long> seatIds = seats.stream().map(Seat::getSeatId).toList();

        if (deactivationGuards != null) {
            for (TheatreDeactivationGuard guard : deactivationGuards) {
                guard.validateCanDeactivateSection(auditorium.getAuditoriumId(), sectionId, seatIds);
            }
        }

        section.setSectionStatus(SectionStatus.INACTIVE);
        for (Seat seat : seats) {
            if (seat.getSeatStatus() == SeatStatus.ACTIVE) {
                seat.setSeatStatus(SeatStatus.INACTIVE);
            }
        }

        if (!seats.isEmpty()) {
            seatRepository.saveAll(seats);
            seatRepository.flush();
        }
        sectionRepository.save(section);
        sectionRepository.flush();

        if (inventorySyncHandlers != null) {
            for (TheatreInventorySyncHandler handler : inventorySyncHandlers) {
                handler.onSectionDeactivated(auditorium.getAuditoriumId(), sectionId, seatIds);
            }
        }

        if (applicationEventPublisher != null) {
            applicationEventPublisher.publishEvent(new TheatreHierarchyStatusChangedEvent(parentTheatre.getTheatreId(), List.of(auditorium.getAuditoriumId())));
        }
        log.info("Deactivated section id: {} and cascaded INACTIVE to active seats", sectionId);
    }

    @Override
    @Transactional
    public void deleteSection(Long sectionId, Long authenticatedUserId, boolean isAdmin) {
        if (!isAdmin) {
            throw new TheatreAccessDeniedException("Only administrators can delete sections");
        }

        Section existing = findSectionById(sectionId);
        validateOwnership(existing.getAuditorium(), authenticatedUserId, isAdmin);

        if (existing.getSectionStatus() == SectionStatus.DELETED) {
            log.info("Section {} is already DELETED; deletion is idempotent for admin", sectionId);
            return;
        }

        Auditorium parentAudi = existing.getAuditorium();
        Theatre parentTheatre = parentAudi.getTheatre();
        Long ownerUserId = parentTheatre.getOwnerUserId();

        // Deterministic Lock Order: User (SHARE) -> Theatre (SHARE) -> Auditorium (PESSIMISTIC_WRITE) -> Section (PESSIMISTIC_WRITE) -> Seats (PESSIMISTIC_WRITE)
        userService.lockUserForShare(ownerUserId);
        theatreRepository.findByIdForShare(parentTheatre.getTheatreId());

        Auditorium auditorium = auditoriumRepository.findByIdForUpdate(parentAudi.getAuditoriumId())
                .or(() -> auditoriumRepository.findById(parentAudi.getAuditoriumId()))
                .orElseThrow(() -> new AuditoriumNotFoundException(parentAudi.getAuditoriumId()));

        Section section = sectionRepository.findByIdForUpdate(sectionId)
                .or(() -> sectionRepository.findById(sectionId))
                .orElseThrow(() -> new SectionNotFoundException(sectionId));

        if (section.getSectionStatus() == SectionStatus.DELETED) {
            return;
        }

        List<Seat> seats = seatRepository.findBySectionSectionIdOrderBySeatIdAscForUpdate(sectionId);
        List<Long> seatIds = seats.stream().map(Seat::getSeatId).toList();

        if (deactivationGuards != null) {
            for (TheatreDeactivationGuard guard : deactivationGuards) {
                guard.validateCanDeleteSection(auditorium.getAuditoriumId(), sectionId, seatIds);
            }
        }

        section.setSectionStatus(SectionStatus.DELETED);
        for (Seat seat : seats) {
            seat.setSeatStatus(SeatStatus.DELETED);
        }

        if (!seats.isEmpty()) {
            seatRepository.saveAll(seats);
        }
        sectionRepository.save(section);

        if (applicationEventPublisher != null) {
            applicationEventPublisher.publishEvent(new TheatreHierarchyStatusChangedEvent(parentTheatre.getTheatreId(), List.of(auditorium.getAuditoriumId())));
        }
        log.info("Soft-deleted section id: {} and cascaded DELETED to seats", sectionId);
    }

    @Override
    @Transactional
    public SectionResponse lockSectionForShare(Long sectionId) {
        Section section = sectionRepository.findByIdForShare(sectionId)
                .or(() -> sectionRepository.findById(sectionId))
                .orElseThrow(() -> new SectionNotFoundException(sectionId));
        refreshIfPresent(section);
        if (section.getSectionStatus() != SectionStatus.ACTIVE) {
            throw new ConflictException("Section " + sectionId + " is " + section.getSectionStatus());
        }
        return sectionMapper.toResponse(section);
    }

    @Override
    @Transactional
    public SectionResponse reactivateSection(Long sectionId, Long authenticatedUserId, boolean isAdmin) {
        Section existing = findSectionById(sectionId);

        if (!isAdmin && existing.getSectionStatus() == SectionStatus.DELETED) {
            throw new SectionNotFoundException(sectionId);
        }

        validateOwnership(existing.getAuditorium(), authenticatedUserId, isAdmin);

        if (existing.getSectionStatus() == SectionStatus.DELETED) {
            throw new ConflictException("Cannot reactivate a DELETED section; use the restore endpoint instead");
        }
        if (existing.getSectionStatus() == SectionStatus.ACTIVE) {
            return sectionMapper.toResponse(existing);
        }

        Auditorium parentAudi = existing.getAuditorium();
        Theatre parentTheatre = parentAudi.getTheatre();
        Long ownerUserId = parentTheatre.getOwnerUserId();

        UserResponse owner = userService.lockUserForShare(ownerUserId);
        if (owner.getRole() != UserRole.HOST || owner.getAccountStatus() != UserAccountStatus.ACTIVE) {
            throw new ConflictException("Cannot reactivate section: owner " + ownerUserId + " is not an active host");
        }

        Theatre theatre = theatreRepository.findByIdForShare(parentTheatre.getTheatreId())
                .or(() -> theatreRepository.findById(parentTheatre.getTheatreId()))
                .orElseThrow(() -> new TheatreNotFoundException(parentTheatre.getTheatreId()));
        if (theatre.getTheatreStatus() != TheatreStatus.ACTIVE) {
            throw new ConflictException("Cannot reactivate section: parent theatre is " + theatre.getTheatreStatus());
        }

        Auditorium auditorium = auditoriumRepository.findByIdForShare(parentAudi.getAuditoriumId())
                .or(() -> auditoriumRepository.findById(parentAudi.getAuditoriumId()))
                .orElseThrow(() -> new AuditoriumNotFoundException(parentAudi.getAuditoriumId()));
        if (auditorium.getAuditoriumStatus() != AuditoriumStatus.ACTIVE) {
            throw new ConflictException("Cannot reactivate section: parent auditorium is " + auditorium.getAuditoriumStatus());
        }

        Section section = sectionRepository.findByIdForUpdate(sectionId)
                .or(() -> sectionRepository.findById(sectionId))
                .orElseThrow(() -> new SectionNotFoundException(sectionId));

        section.setSectionStatus(SectionStatus.ACTIVE);
        Section saved = sectionRepository.save(section);
        sectionRepository.flush();

        List<Long> sectionSeatIds = seatRepository.findBySectionSectionIdOrderBySeatIdAscForUpdate(sectionId).stream()
                .map(Seat::getSeatId)
                .toList();
        if (inventorySyncHandlers != null) {
            for (TheatreInventorySyncHandler handler : inventorySyncHandlers) {
                handler.onSectionReactivated(auditorium.getAuditoriumId(), sectionId, sectionSeatIds);
            }
        }

        if (applicationEventPublisher != null) {
            applicationEventPublisher.publishEvent(new TheatreHierarchyStatusChangedEvent(parentTheatre.getTheatreId(), List.of(parentAudi.getAuditoriumId())));
        }
        log.info("User {} (admin={}) reactivated section id: {}", authenticatedUserId, isAdmin, sectionId);
        return sectionMapper.toResponse(saved);
    }

    @Override
    @Transactional
    public SectionResponse reactivateSection(Long sectionId, Long adminUserId) {
        return reactivateSection(sectionId, adminUserId, true);
    }

    @Override
    @Transactional
    public SectionResponse restoreSection(Long sectionId, Long authenticatedAdminId) {
        Section existing = findSectionById(sectionId);
        if (existing.getSectionStatus() != SectionStatus.DELETED) {
            throw new ConflictException("Cannot restore a section that is not DELETED");
        }

        Auditorium parentAudi = existing.getAuditorium();
        Theatre parentTheatre = parentAudi.getTheatre();
        Long ownerUserId = parentTheatre.getOwnerUserId();

        UserResponse owner = userService.lockUserForShare(ownerUserId);
        if (owner.getRole() != UserRole.HOST || owner.getAccountStatus() != UserAccountStatus.ACTIVE) {
            throw new ConflictException("Cannot restore section: owner " + ownerUserId + " is not an active host");
        }

        Theatre theatre = theatreRepository.findByIdForShare(parentTheatre.getTheatreId())
                .or(() -> theatreRepository.findById(parentTheatre.getTheatreId()))
                .orElseThrow(() -> new TheatreNotFoundException(parentTheatre.getTheatreId()));
        if (theatre.getTheatreStatus() != TheatreStatus.ACTIVE) {
            throw new ConflictException("Cannot restore section: parent theatre is " + theatre.getTheatreStatus());
        }

        Auditorium auditorium = auditoriumRepository.findByIdForShare(parentAudi.getAuditoriumId())
                .or(() -> auditoriumRepository.findById(parentAudi.getAuditoriumId()))
                .orElseThrow(() -> new AuditoriumNotFoundException(parentAudi.getAuditoriumId()));
        if (auditorium.getAuditoriumStatus() != AuditoriumStatus.ACTIVE) {
            throw new ConflictException("Cannot restore section: parent auditorium is " + auditorium.getAuditoriumStatus());
        }

        Section section = sectionRepository.findByIdForUpdate(sectionId)
                .or(() -> sectionRepository.findById(sectionId))
                .orElseThrow(() -> new SectionNotFoundException(sectionId));

        section.setSectionStatus(SectionStatus.ACTIVE);
        Section saved = sectionRepository.save(section);
        if (applicationEventPublisher != null) {
            applicationEventPublisher.publishEvent(new TheatreHierarchyStatusChangedEvent(parentTheatre.getTheatreId(), List.of(parentAudi.getAuditoriumId())));
        }
        log.info("Admin {} restored section id: {}", authenticatedAdminId, sectionId);
        return sectionMapper.toResponse(saved);
    }

    private Section findSectionById(Long sectionId) {
        return sectionRepository.findById(sectionId)
                .or(() -> sectionRepository.findByIdForUpdate(sectionId))
                .orElseThrow(() -> new SectionNotFoundException(sectionId));
    }

    private Auditorium findAuditoriumById(Long auditoriumId) {
        return auditoriumRepository.findById(auditoriumId)
                .or(() -> auditoriumRepository.findByIdForUpdate(auditoriumId))
                .orElseThrow(() -> new AuditoriumNotFoundException(auditoriumId));
    }

    private void validateOwnership(Auditorium auditorium, Long authenticatedUserId, boolean isAdmin) {
        if (!isAdmin && !auditorium.getTheatre().getOwnerUserId().equals(authenticatedUserId)) {
            throw new TheatreAccessDeniedException(String.format(
                    "User %d does not have ownership permission for theatre %d",
                    authenticatedUserId, auditorium.getTheatre().getTheatreId()));
        }
    }
}
