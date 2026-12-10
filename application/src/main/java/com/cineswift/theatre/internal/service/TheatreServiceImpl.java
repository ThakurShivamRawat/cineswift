package com.cineswift.theatre.internal.service;

import com.cineswift.common.dto.PageResponse;
import com.cineswift.common.exception.ConflictException;
import com.cineswift.theatre.api.dto.CreateTheatreRequest;
import com.cineswift.theatre.api.dto.NearbyTheatreResponse;
import com.cineswift.theatre.api.dto.TheatreManagementResponse;
import com.cineswift.theatre.api.dto.TheatrePublicResponse;
import com.cineswift.theatre.api.dto.UpdateTheatreRequest;
import com.cineswift.theatre.api.event.TheatreHierarchyStatusChangedEvent;
import com.cineswift.theatre.api.exception.TheatreAccessDeniedException;
import com.cineswift.theatre.api.exception.TheatreNotFoundException;
import com.cineswift.theatre.api.model.AuditoriumStatus;
import com.cineswift.theatre.api.model.SeatStatus;
import com.cineswift.theatre.api.model.SectionStatus;
import com.cineswift.theatre.api.model.TheatreStatus;
import com.cineswift.theatre.api.service.TheatreService;
import com.cineswift.theatre.api.spi.TheatreDeactivationGuard;
import com.cineswift.theatre.internal.mapper.TheatreMapper;
import com.cineswift.theatre.internal.model.Auditorium;
import com.cineswift.theatre.internal.model.Seat;
import com.cineswift.theatre.internal.model.Section;
import com.cineswift.theatre.internal.model.Theatre;
import com.cineswift.theatre.internal.repository.AuditoriumRepository;
import com.cineswift.theatre.internal.repository.NearbyTheatreProjection;
import com.cineswift.theatre.internal.repository.SeatRepository;
import com.cineswift.theatre.internal.repository.SectionRepository;
import com.cineswift.theatre.internal.repository.TheatreRepository;
import com.cineswift.user.api.dto.UserResponse;
import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.theatre.api.dto.ScheduleDayShowsResponse;
import com.cineswift.theatre.api.dto.TheatreScheduleShowItemResponse;
import com.cineswift.theatre.api.dto.TheatreWeeklyScheduleResponse;
import com.cineswift.user.api.model.UserRole;
import com.cineswift.user.api.service.UserService;
import jakarta.persistence.criteria.Predicate;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import com.cineswift.schedule.api.service.ScheduleService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
@Slf4j
public class TheatreServiceImpl implements TheatreService {

    private final TheatreRepository theatreRepository;
    private final AuditoriumRepository auditoriumRepository;
    private final SectionRepository sectionRepository;
    private final SeatRepository seatRepository;
    private final TheatreMapper theatreMapper;
    private final UserService userService;
    private final List<TheatreDeactivationGuard> deactivationGuards;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final ObjectProvider<ScheduleService> scheduleServiceProvider;
    private final ObjectProvider<com.cineswift.schedule.internal.repository.ScheduleRepository> scheduleRepositoryProvider;
    private final ObjectProvider<com.cineswift.show.internal.repository.ShowRepository> showRepositoryProvider;
    private final ObjectProvider<com.cineswift.movie.internal.repository.MovieRepository> movieRepositoryProvider;
    private final ObjectProvider<com.cineswift.movie.internal.repository.ProjectionRepository> projectionRepositoryProvider;
    private final ObjectProvider<java.time.Clock> clockProvider;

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
    public TheatreManagementResponse createTheatre(CreateTheatreRequest request, Long authenticatedUserId, boolean isAdmin) {
        Long ownerUserId;
        if (isAdmin) {
            if (request.getOwnerUserId() == null) {
                throw new IllegalArgumentException("Admin-created theatres must specify an existing active host as the owner");
            }
            if (!userService.existsActiveHostById(request.getOwnerUserId())) {
                throw new IllegalArgumentException(String.format(
                        "Owner user ID %d is not an existing active user with HOST role", request.getOwnerUserId()));
            }
            userService.lockAndValidateActiveHost(request.getOwnerUserId());
            ownerUserId = request.getOwnerUserId();
        } else {
            userService.lockAndValidateActiveHost(authenticatedUserId);
            ownerUserId = authenticatedUserId;
        }

        Theatre theatre = Theatre.builder()
                .theatreName(request.getTheatreName())
                .theatreLatitude(request.getTheatreLatitude())
                .theatreLongitude(request.getTheatreLongitude())
                .theatreStatus(TheatreStatus.ACTIVE)
                .state(request.getState())
                .addressLine(request.getAddressLine())
                .locality(request.getLocality())
                .pincode(request.getPincode())
                .city(request.getCity())
                .ownerUserId(ownerUserId)
                .build();

        Theatre savedTheatre = theatreRepository.save(theatre);
        log.info("Created theatre id: {} owned by userId: {}", savedTheatre.getTheatreId(), ownerUserId);
        return theatreMapper.toManagementResponse(savedTheatre);
    }

    @Override
    @Transactional(readOnly = true)
    public TheatrePublicResponse getPublicTheatre(Long theatreId) {
        Theatre theatre = findTheatreById(theatreId);
        if (theatre.getTheatreStatus() != TheatreStatus.ACTIVE) {
            throw new TheatreNotFoundException(theatreId);
        }
        return theatreMapper.toPublicResponse(theatre);
    }

    @Override
    @Transactional(readOnly = true, noRollbackFor = com.cineswift.theatre.api.exception.TheatreAccessDeniedException.class)
    public TheatreManagementResponse getManagementTheatre(Long theatreId, Long authenticatedUserId, boolean isAdmin) {
        Theatre theatre = findTheatreById(theatreId);
        if (!isAdmin) {
            validateOwnership(theatre, authenticatedUserId, false);
            if (theatre.getTheatreStatus() == TheatreStatus.DELETED) {
                throw new TheatreNotFoundException(theatreId);
            }
        }
        return theatreMapper.toManagementResponse(theatre);
    }

    @Override
    @Transactional(readOnly = true)
    public List<TheatrePublicResponse> getAllActiveTheatres() {
        List<Theatre> activeTheatres = theatreRepository.findByTheatreStatus(TheatreStatus.ACTIVE);
        return theatreMapper.toPublicResponseList(activeTheatres);
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> getDistinctActiveCities() {
        return theatreRepository.findDistinctActiveCities();
    }

    @Override
    @Transactional(readOnly = true)
    public List<TheatreManagementResponse> getMyTheatres(Long authenticatedUserId) {
        List<Theatre> myTheatres = theatreRepository.findByOwnerUserIdAndTheatreStatusNotOrderByTheatreIdAsc(
                authenticatedUserId, TheatreStatus.DELETED);
        return theatreMapper.toManagementResponseList(myTheatres);
    }

    @Override
    @Transactional(readOnly = true)
    public List<TheatreManagementResponse> getAllTheatresForAdmin() {
        List<Theatre> allTheatres = theatreRepository.findAll();
        return theatreMapper.toManagementResponseList(allTheatres);
    }

    @Override
    @Transactional(readOnly = true)
    public List<TheatrePublicResponse> searchTheatresPublic(
            String search, String city, String state, String locality, String pincode) {
        Sort sort = Sort.by(Sort.Direction.ASC, "theatreName").and(Sort.by(Sort.Direction.ASC, "theatreId"));
        List<Theatre> theatres = theatreRepository.findAll(
                buildTheatreSpecification(null, TheatreStatus.ACTIVE, null, search, city, state, locality, pincode), sort);
        return theatreMapper.toPublicResponseList(theatres);
    }

    @Override
    @Transactional(readOnly = true)
    public List<TheatreManagementResponse> searchTheatresAdmin(
            String search, String city, String state, String locality, String pincode, TheatreStatus status) {
        Sort sort = Sort.by(Sort.Direction.ASC, "theatreName").and(Sort.by(Sort.Direction.ASC, "theatreId"));
        List<Theatre> theatres = theatreRepository.findAll(
                buildTheatreSpecification(null, status, null, search, city, state, locality, pincode), sort);
        return theatreMapper.toManagementResponseList(theatres);
    }

    @Override
    @Transactional(readOnly = true)
    public List<TheatreManagementResponse> searchTheatresHost(
            Long hostUserId, String search, String city, String state, String locality, String pincode, TheatreStatus status) {
        Sort sort = Sort.by(Sort.Direction.ASC, "theatreName").and(Sort.by(Sort.Direction.ASC, "theatreId"));
        Specification<Theatre> spec;
        if (status != null && status != TheatreStatus.DELETED) {
            spec = buildTheatreSpecification(hostUserId, status, null, search, city, state, locality, pincode);
        } else {
            spec = buildTheatreSpecification(hostUserId, null, TheatreStatus.DELETED, search, city, state, locality, pincode);
        }
        List<Theatre> theatres = theatreRepository.findAll(spec, sort);
        return theatreMapper.toManagementResponseList(theatres);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<NearbyTheatreResponse> getNearbyTheatres(
            double latitude, double longitude, double radiusKm, int page, int size) {
        if (latitude < -90.0 || latitude > 90.0) {
            throw new IllegalArgumentException("Latitude must be between -90.0 and 90.0");
        }
        if (longitude < -180.0 || longitude > 180.0) {
            throw new IllegalArgumentException("Longitude must be between -180.0 and 180.0");
        }
        if (radiusKm <= 0.0 || radiusKm > 100.0) {
            throw new IllegalArgumentException("Radius must be greater than 0 and at most 100 km");
        }
        if (page < 0) {
            throw new IllegalArgumentException("Page index must not be negative");
        }
        if (size < 1 || size > 50) {
            throw new IllegalArgumentException("Page size must be between 1 and 50");
        }

        int offset = page * size;
        int limit = size;

        List<NearbyTheatreProjection> projections = theatreRepository.findNearbyActiveTheatres(
                latitude, longitude, radiusKm, limit, offset);
        long totalElements = theatreRepository.countNearbyActiveTheatres(latitude, longitude, radiusKm);

        List<NearbyTheatreResponse> content = projections.stream()
                .map(p -> NearbyTheatreResponse.builder()
                        .theatreId(p.getTheatreId())
                        .theatreName(p.getTheatreName())
                        .theatreLatitude(p.getTheatreLatitude())
                        .theatreLongitude(p.getTheatreLongitude())
                        .theatreStatus(TheatreStatus.valueOf(p.getTheatreStatus()))
                        .addressLine(p.getAddressLine())
                        .locality(p.getLocality())
                        .city(p.getCity())
                        .state(p.getState())
                        .pincode(p.getPincode())
                        .distanceKm(p.getDistanceKm())
                        .build())
                .toList();

        int totalPages = size > 0 ? (int) Math.ceil((double) totalElements / size) : 0;

        return PageResponse.<NearbyTheatreResponse>builder()
                .content(content)
                .page(page)
                .size(size)
                .totalElements(totalElements)
                .totalPages(totalPages)
                .build();
    }

    private Specification<Theatre> buildTheatreSpecification(
            Long ownerUserId,
            TheatreStatus status,
            TheatreStatus excludeStatus,
            String search,
            String city,
            String state,
            String locality,
            String pincode) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new java.util.ArrayList<>();
            if (ownerUserId != null) {
                predicates.add(cb.equal(root.get("ownerUserId"), ownerUserId));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("theatreStatus"), status));
            }
            if (excludeStatus != null) {
                predicates.add(cb.notEqual(root.get("theatreStatus"), excludeStatus));
            }
            if (search != null && !search.trim().isEmpty()) {
                predicates.add(cb.like(cb.lower(root.get("theatreName")), "%" + search.trim().toLowerCase() + "%"));
            }
            if (city != null && !city.trim().isEmpty()) {
                predicates.add(cb.equal(cb.lower(root.get("city")), city.trim().toLowerCase()));
            }
            if (state != null && !state.trim().isEmpty()) {
                predicates.add(cb.equal(cb.lower(root.get("state")), state.trim().toLowerCase()));
            }
            if (locality != null && !locality.trim().isEmpty()) {
                predicates.add(cb.equal(cb.lower(root.get("locality")), locality.trim().toLowerCase()));
            }
            if (pincode != null && !pincode.trim().isEmpty()) {
                predicates.add(cb.equal(root.get("pincode"), pincode.trim()));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    @Override
    @Transactional
    public TheatreManagementResponse updateTheatre(Long theatreId, UpdateTheatreRequest request, Long authenticatedUserId, boolean isAdmin) {
        if (request.getOwnerUserId() != null) {
            if (!isAdmin) {
                throw new TheatreAccessDeniedException("Hosts cannot transfer theatre ownership");
            }
            Theatre existing = findTheatreById(theatreId);
            if (!request.getOwnerUserId().equals(existing.getOwnerUserId())) {
                Long currentOwnerUserId = existing.getOwnerUserId();
                Long newOwnerUserId = request.getOwnerUserId();

                List<Long> userIds = Stream.of(currentOwnerUserId, newOwnerUserId).sorted().toList();
                userService.lockUsersForOwnershipTransfer(userIds);

                Theatre theatre = theatreRepository.findByIdForUpdate(theatreId)
                        .or(() -> theatreRepository.findById(theatreId))
                        .orElseThrow(() -> new TheatreNotFoundException(theatreId));

                if (!theatre.getOwnerUserId().equals(currentOwnerUserId)) {
                    throw new ConflictException("Theatre ownership was concurrently modified");
                }

                userService.lockAndValidateActiveHost(newOwnerUserId);

                theatre.setOwnerUserId(newOwnerUserId);
                theatre.setTheatreName(request.getTheatreName());
                theatre.setTheatreLatitude(request.getTheatreLatitude());
                theatre.setTheatreLongitude(request.getTheatreLongitude());
                theatre.setState(request.getState());
                theatre.setAddressLine(request.getAddressLine());
                theatre.setLocality(request.getLocality());
                theatre.setPincode(request.getPincode());
                theatre.setCity(request.getCity());

                Theatre saved = theatreRepository.save(theatre);
                log.info("Admin {} transferred ownership of theatre {} from user {} to user {}",
                        authenticatedUserId, theatreId, currentOwnerUserId, newOwnerUserId);
                return theatreMapper.toManagementResponse(saved);
            }
        }

        Theatre theatre = theatreRepository.findByIdForUpdate(theatreId)
                .or(() -> theatreRepository.findById(theatreId))
                .orElseThrow(() -> new TheatreNotFoundException(theatreId));
        validateOwnership(theatre, authenticatedUserId, isAdmin);

        if (!isAdmin && theatre.getTheatreStatus() == TheatreStatus.DELETED) {
            throw new TheatreNotFoundException(theatreId);
        }

        theatre.setTheatreName(request.getTheatreName());
        theatre.setTheatreLatitude(request.getTheatreLatitude());
        theatre.setTheatreLongitude(request.getTheatreLongitude());
        theatre.setState(request.getState());
        theatre.setAddressLine(request.getAddressLine());
        theatre.setLocality(request.getLocality());
        theatre.setPincode(request.getPincode());
        theatre.setCity(request.getCity());

        Theatre updatedTheatre = theatreRepository.save(theatre);
        log.info("Updated theatre id: {}", updatedTheatre.getTheatreId());
        return theatreMapper.toManagementResponse(updatedTheatre);
    }

    @Override
    @Transactional
    public void deactivateTheatre(Long theatreId, Long authenticatedUserId, boolean isAdmin) {
        Theatre theatre = theatreRepository.findByIdForUpdate(theatreId)
                .or(() -> theatreRepository.findById(theatreId))
                .orElseThrow(() -> new TheatreNotFoundException(theatreId));
        validateOwnership(theatre, authenticatedUserId, isAdmin);

        if (!isAdmin && theatre.getTheatreStatus() == TheatreStatus.DELETED) {
            throw new TheatreNotFoundException(theatreId);
        }
        if (isAdmin && theatre.getTheatreStatus() == TheatreStatus.DELETED) {
            throw new ConflictException("Cannot deactivate a DELETED theatre");
        }
        if (theatre.getTheatreStatus() == TheatreStatus.INACTIVE) {
            log.info("Theatre {} is already INACTIVE; deactivation is idempotent", theatreId);
            return;
        }

        List<Auditorium> auditoriums = auditoriumRepository != null
                ? auditoriumRepository.findByTheatreTheatreIdOrderByAuditoriumIdAscForUpdate(theatreId)
                : List.of();
        List<Long> auditoriumIds = auditoriums.stream().map(Auditorium::getAuditoriumId).toList();

        List<Section> sections = List.of();
        List<Seat> seats = List.of();
        if (!auditoriumIds.isEmpty() && sectionRepository != null) {
            sections = sectionRepository.findByAuditoriumAuditoriumIdInOrderBySectionIdAscForUpdate(auditoriumIds);
            List<Long> sectionIds = sections.stream().map(Section::getSectionId).toList();
            if (!sectionIds.isEmpty() && seatRepository != null) {
                seats = seatRepository.findBySectionSectionIdInOrderBySeatIdAscForUpdate(sectionIds);
            }
        }

        if (deactivationGuards != null) {
            for (TheatreDeactivationGuard guard : deactivationGuards) {
                guard.validateCanDeactivateTheatre(theatreId, auditoriumIds);
            }
        }

        theatre.setTheatreStatus(TheatreStatus.INACTIVE);
        for (Auditorium auditorium : auditoriums) {
            if (auditorium.getAuditoriumStatus() == AuditoriumStatus.ACTIVE) {
                auditorium.setAuditoriumStatus(AuditoriumStatus.INACTIVE);
            }
        }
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

        if (!seats.isEmpty() && seatRepository != null) {
            seatRepository.saveAll(seats);
        }
        if (!sections.isEmpty() && sectionRepository != null) {
            sectionRepository.saveAll(sections);
        }
        if (!auditoriums.isEmpty() && auditoriumRepository != null) {
            auditoriumRepository.saveAll(auditoriums);
        }
        theatreRepository.save(theatre);

        if (applicationEventPublisher != null) {
            applicationEventPublisher.publishEvent(new TheatreHierarchyStatusChangedEvent(theatreId, auditoriumIds));
        }
        log.info("Deactivated theatre id: {} and cascaded INACTIVE to active physical resources", theatreId);
    }

    @Override
    @Transactional
    public void deleteTheatre(Long theatreId, Long authenticatedUserId, boolean isAdmin) {
        Theatre theatre = theatreRepository.findByIdForUpdate(theatreId)
                .or(() -> theatreRepository.findById(theatreId))
                .orElseThrow(() -> new TheatreNotFoundException(theatreId));
        validateOwnership(theatre, authenticatedUserId, isAdmin);

        if (theatre.getTheatreStatus() == TheatreStatus.DELETED) {
            if (!isAdmin) {
                throw new TheatreNotFoundException(theatreId);
            }
            log.info("Theatre {} is already DELETED; deletion is idempotent for admin", theatreId);
            return;
        }

        List<Auditorium> auditoriums = auditoriumRepository != null
                ? auditoriumRepository.findByTheatreTheatreIdOrderByAuditoriumIdAscForUpdate(theatreId)
                : List.of();
        List<Long> auditoriumIds = auditoriums.stream().map(Auditorium::getAuditoriumId).toList();

        List<Section> sections = List.of();
        List<Seat> seats = List.of();
        if (!auditoriumIds.isEmpty() && sectionRepository != null) {
            sections = sectionRepository.findByAuditoriumAuditoriumIdInOrderBySectionIdAscForUpdate(auditoriumIds);
            List<Long> sectionIds = sections.stream().map(Section::getSectionId).toList();
            if (!sectionIds.isEmpty() && seatRepository != null) {
                seats = seatRepository.findBySectionSectionIdInOrderBySeatIdAscForUpdate(sectionIds);
            }
        }

        if (deactivationGuards != null) {
            for (TheatreDeactivationGuard guard : deactivationGuards) {
                guard.validateCanDeleteTheatre(theatreId, auditoriumIds);
            }
        }

        theatre.setTheatreStatus(TheatreStatus.DELETED);
        for (Auditorium auditorium : auditoriums) {
            auditorium.setAuditoriumStatus(AuditoriumStatus.DELETED);
        }
        for (Section section : sections) {
            section.setSectionStatus(SectionStatus.DELETED);
        }
        for (Seat seat : seats) {
            seat.setSeatStatus(SeatStatus.DELETED);
        }

        if (!seats.isEmpty() && seatRepository != null) {
            seatRepository.saveAll(seats);
        }
        if (!sections.isEmpty() && sectionRepository != null) {
            sectionRepository.saveAll(sections);
        }
        if (!auditoriums.isEmpty() && auditoriumRepository != null) {
            auditoriumRepository.saveAll(auditoriums);
        }
        theatreRepository.save(theatre);

        if (applicationEventPublisher != null) {
            applicationEventPublisher.publishEvent(new TheatreHierarchyStatusChangedEvent(theatreId, auditoriumIds));
        }
        log.info("Soft-deleted theatre id: {} and cascaded DELETED to all physical resources", theatreId);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void deactivateAllTheatresForHost(Long hostUserId) {
        List<Theatre> theatres = theatreRepository.findByOwnerUserIdOrderByTheatreIdAscForUpdate(hostUserId);
        if (theatres.isEmpty()) {
            log.info("Host {} owns no theatres to deactivate", hostUserId);
            return;
        }

        for (Theatre theatre : theatres) {
            if (theatre.getTheatreStatus() == TheatreStatus.ACTIVE) {
                theatre.setTheatreStatus(TheatreStatus.INACTIVE);
            }
        }

        List<Long> theatreIds = theatres.stream().map(Theatre::getTheatreId).toList();

        // Step 2 in canonical lock order: Deactivate schedules right after theatres
        ScheduleService scheduleService = scheduleServiceProvider.getObject();
        scheduleService.deactivateAllSchedulesForTheatres(theatreIds);

        List<Auditorium> auditoriums = auditoriumRepository.findByTheatreTheatreIdInOrderByAuditoriumIdAscForUpdate(theatreIds);
        for (Auditorium auditorium : auditoriums) {
            if (auditorium.getAuditoriumStatus() == AuditoriumStatus.ACTIVE) {
                auditorium.setAuditoriumStatus(AuditoriumStatus.INACTIVE);
            }
        }

        List<Long> auditoriumIds = auditoriums.stream().map(Auditorium::getAuditoriumId).toList();
        if (!auditoriumIds.isEmpty()) {
            List<Section> sections = sectionRepository.findByAuditoriumAuditoriumIdInOrderBySectionIdAscForUpdate(auditoriumIds);
            for (Section section : sections) {
                if (section.getSectionStatus() == SectionStatus.ACTIVE) {
                    section.setSectionStatus(SectionStatus.INACTIVE);
                }
            }
            List<Long> sectionIds = sections.stream().map(Section::getSectionId).toList();
            if (!sectionIds.isEmpty()) {
                List<Seat> seats = seatRepository.findBySectionSectionIdInOrderBySeatIdAscForUpdate(sectionIds);
                for (Seat seat : seats) {
                    if (seat.getSeatStatus() == SeatStatus.ACTIVE) {
                        seat.setSeatStatus(SeatStatus.INACTIVE);
                    }
                }
                seatRepository.saveAll(seats);
            }
            sectionRepository.saveAll(sections);
        }

        auditoriumRepository.saveAll(auditoriums);
        theatreRepository.saveAll(theatres);

        if (applicationEventPublisher != null) {
            applicationEventPublisher.publishEvent(new TheatreHierarchyStatusChangedEvent(null, auditoriumIds));
        }
        log.info("Host {} deactivation cascaded INACTIVE to {} theatres and their physical hierarchies",
                hostUserId, theatres.size());
    }

    @Override
    @Transactional
    public TheatreManagementResponse reactivateTheatre(Long theatreId, Long authenticatedUserId, boolean isAdmin) {
        Theatre existing = findTheatreById(theatreId);
        validateOwnership(existing, authenticatedUserId, isAdmin);

        if (!isAdmin && existing.getTheatreStatus() == TheatreStatus.DELETED) {
            throw new TheatreNotFoundException(theatreId);
        }

        UserResponse owner = userService.lockUserForShare(existing.getOwnerUserId());
        if (owner.getRole() != UserRole.HOST || owner.getAccountStatus() != UserAccountStatus.ACTIVE) {
            throw new ConflictException("Cannot reactivate theatre: owner " + owner.getUserId() + " is not an active host");
        }

        Theatre theatre = theatreRepository.findByIdForUpdate(theatreId)
                .or(() -> theatreRepository.findById(theatreId))
                .orElseThrow(() -> new TheatreNotFoundException(theatreId));

        if (!theatre.getOwnerUserId().equals(owner.getUserId())) {
            throw new ConflictException("Theatre owner changed concurrently");
        }

        theatre.setTheatreStatus(TheatreStatus.ACTIVE);
        Theatre saved = theatreRepository.save(theatre);
        List<Auditorium> auditoriums = auditoriumRepository != null
                ? auditoriumRepository.findByTheatreTheatreId(theatreId)
                : List.of();
        List<Long> auditoriumIds = auditoriums.stream().map(Auditorium::getAuditoriumId).toList();
        if (applicationEventPublisher != null) {
            applicationEventPublisher.publishEvent(new TheatreHierarchyStatusChangedEvent(theatreId, auditoriumIds));
        }
        log.info("User {} reactivated theatre id: {}", authenticatedUserId, theatreId);
        return theatreMapper.toManagementResponse(saved);
    }

    @Override
    @Transactional
    public TheatreManagementResponse reactivateTheatre(Long theatreId, Long adminUserId) {
        return reactivateTheatre(theatreId, adminUserId, true);
    }

    @Override
    @Transactional
    public TheatreManagementResponse restoreTheatre(Long theatreId, Long authenticatedAdminId) {
        Theatre existing = findTheatreById(theatreId);

        UserResponse owner = userService.lockUserForShare(existing.getOwnerUserId());
        if (owner.getRole() != UserRole.HOST || owner.getAccountStatus() != UserAccountStatus.ACTIVE) {
            throw new ConflictException("Cannot restore theatre: owner " + owner.getUserId() + " is not an active host");
        }

        Theatre theatre = theatreRepository.findByIdForUpdate(theatreId)
                .or(() -> theatreRepository.findById(theatreId))
                .orElseThrow(() -> new TheatreNotFoundException(theatreId));

        theatre.setTheatreStatus(TheatreStatus.ACTIVE);
        Theatre saved = theatreRepository.save(theatre);
        List<Auditorium> auditoriums = auditoriumRepository != null
                ? auditoriumRepository.findByTheatreTheatreId(theatreId)
                : List.of();
        List<Long> auditoriumIds = auditoriums.stream().map(Auditorium::getAuditoriumId).toList();
        if (applicationEventPublisher != null) {
            applicationEventPublisher.publishEvent(new TheatreHierarchyStatusChangedEvent(theatreId, auditoriumIds));
        }
        log.info("Admin {} restored theatre id: {}", authenticatedAdminId, theatreId);
        return theatreMapper.toManagementResponse(saved);
    }

    @Override
    @Transactional
    public TheatreManagementResponse lockTheatreForShare(Long theatreId) {
        Theatre theatre = theatreRepository.findByIdForShare(theatreId)
                .or(() -> theatreRepository.findById(theatreId))
                .orElseThrow(() -> new TheatreNotFoundException(theatreId));
        refreshIfPresent(theatre);
        if (theatre.getTheatreStatus() != TheatreStatus.ACTIVE) {
            throw new ConflictException("Theatre " + theatreId + " is " + theatre.getTheatreStatus());
        }
        return theatreMapper.toManagementResponse(theatre);
    }

    @Override
    @Transactional
    public TheatreManagementResponse lockTheatreForUpdate(Long theatreId) {
        Theatre theatre = theatreRepository.findByIdForUpdate(theatreId)
                .or(() -> theatreRepository.findById(theatreId))
                .orElseThrow(() -> new TheatreNotFoundException(theatreId));
        refreshIfPresent(theatre);
        return theatreMapper.toManagementResponse(theatre);
    }

    private Theatre findTheatreById(Long theatreId) {
        return theatreRepository.findById(theatreId)
                .or(() -> theatreRepository.findByIdForUpdate(theatreId))
                .orElseThrow(() -> new TheatreNotFoundException(theatreId));
    }

    private void validateOwnership(Theatre theatre, Long authenticatedUserId, boolean isAdmin) {
        if (!isAdmin && !theatre.getOwnerUserId().equals(authenticatedUserId)) {
            throw new TheatreAccessDeniedException(String.format(
                    "User %d does not have ownership permission for theatre %d",
                    authenticatedUserId, theatre.getTheatreId()));
        }
    }

    @Override
    @Transactional(readOnly = true)
    public TheatreWeeklyScheduleResponse getTheatreWeeklySchedule(
            Long theatreId, LocalDate weekStartDate, boolean isAdmin) {
        Theatre theatre = theatreRepository.findById(theatreId)
                .orElseThrow(() -> new TheatreNotFoundException(theatreId));

        if (!isAdmin && theatre.getTheatreStatus() != TheatreStatus.ACTIVE) {
            throw new TheatreNotFoundException(theatreId);
        }

        Clock clock = clockProvider.getIfAvailable();
        ZoneId zone = ZoneId.of("Asia/Kolkata");
        LocalDate effectiveToday = clock != null ? LocalDate.now(clock) : LocalDate.now(zone);

        LocalDate friday;
        if (weekStartDate == null) {
            friday = effectiveToday.with(TemporalAdjusters.previousOrSame(DayOfWeek.FRIDAY));
        } else {
            if (weekStartDate.getDayOfWeek() != DayOfWeek.FRIDAY) {
                throw new IllegalArgumentException(
                        "weekStartDate must be a Friday (received " + weekStartDate.getDayOfWeek() + ")");
            }
            friday = weekStartDate;
        }

        LocalDate thursday = friday.plusDays(6);

        com.cineswift.schedule.internal.repository.ScheduleRepository schedRepo = scheduleRepositoryProvider.getIfAvailable();
        com.cineswift.show.internal.repository.ShowRepository showRepo = showRepositoryProvider.getIfAvailable();
        com.cineswift.movie.internal.repository.MovieRepository movRepo = movieRepositoryProvider.getIfAvailable();
        com.cineswift.movie.internal.repository.ProjectionRepository projRepo = projectionRepositoryProvider.getIfAvailable();

        Optional<com.cineswift.schedule.internal.model.Schedule> schedOpt = schedRepo != null
                ? schedRepo.findByTheatreIdAndFromDateAndToDate(theatreId, friday, thursday)
                : Optional.empty();

        if (schedOpt.isEmpty() || (!isAdmin && schedOpt.get().getScheduleStatus() != com.cineswift.schedule.api.model.ScheduleStatus.ACTIVE)) {
            List<ScheduleDayShowsResponse> emptyDays = new ArrayList<>();
            for (int i = 0; i < 7; i++) {
                LocalDate d = friday.plusDays(i);
                emptyDays.add(ScheduleDayShowsResponse.builder()
                        .date(d)
                        .dayOfWeek(d.getDayOfWeek().name())
                        .shows(List.of())
                        .build());
            }
            return TheatreWeeklyScheduleResponse.builder()
                    .theatreId(theatre.getTheatreId())
                    .theatreName(theatre.getTheatreName())
                    .scheduleId(null)
                    .fromDate(friday)
                    .toDate(thursday)
                    .scheduleStatus(null)
                    .days(emptyDays)
                    .build();
        }

        com.cineswift.schedule.internal.model.Schedule schedule = schedOpt.get();
        List<com.cineswift.show.internal.model.Show> allShows = showRepo != null ? showRepo.findByScheduleId(schedule.getScheduleId()) : List.of();

        List<com.cineswift.show.internal.model.Show> activeShows = allShows.stream()
                .filter(s -> isAdmin || s.getShowStatus() == com.cineswift.show.api.model.ShowStatus.SCHEDULED)
                .sorted(Comparator.comparing(com.cineswift.show.internal.model.Show::getShowDate)
                        .thenComparing(com.cineswift.show.internal.model.Show::getShowStartTime))
                .toList();

        Map<Long, String> audiNameCache = new HashMap<>();
        Map<Long, String> movieTitleCache = new HashMap<>();
        Map<Long, String> projFormatCache = new HashMap<>();

        Map<LocalDate, List<TheatreScheduleShowItemResponse>> showsByDate = new HashMap<>();
        for (com.cineswift.show.internal.model.Show s : activeShows) {
            String audiName = audiNameCache.computeIfAbsent(s.getAuditoriumId(), id -> {
                Auditorium a = auditoriumRepository.findById(id).orElse(null);
                return a != null ? a.getAuditoriumName() : "Unknown";
            });

            String movieTitle = movieTitleCache.computeIfAbsent(s.getMovieId(), id -> {
                if (movRepo == null) return "Unknown";
                com.cineswift.movie.internal.model.Movie m = movRepo.findById(id).orElse(null);
                return m != null ? m.getMovieTitle() : "Unknown";
            });

            String projFormat = projFormatCache.computeIfAbsent(s.getProjectionId(), id -> {
                if (projRepo == null) return "Unknown";
                com.cineswift.movie.internal.model.Projection p = projRepo.findById(id).orElse(null);
                return p != null ? p.getProjectionName() : "Unknown";
            });

            TheatreScheduleShowItemResponse item = TheatreScheduleShowItemResponse.builder()
                    .showId(s.getShowId())
                    .movieId(s.getMovieId())
                    .movieTitle(movieTitle)
                    .movieReleaseId(s.getMovieReleaseId())
                    .auditoriumId(s.getAuditoriumId())
                    .auditoriumName(audiName)
                    .projectionId(s.getProjectionId())
                    .projectionFormat(projFormat)
                    .showDate(s.getShowDate())
                    .showStartTime(s.getShowStartTime())
                    .showStatus(s.getShowStatus())
                    .build();

            showsByDate.computeIfAbsent(s.getShowDate(), k -> new ArrayList<>()).add(item);
        }

        List<ScheduleDayShowsResponse> days = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            LocalDate d = friday.plusDays(i);
            List<TheatreScheduleShowItemResponse> dayShows = showsByDate.getOrDefault(d, List.of());
            days.add(ScheduleDayShowsResponse.builder()
                    .date(d)
                    .dayOfWeek(d.getDayOfWeek().name())
                    .shows(dayShows)
                    .build());
        }

        return TheatreWeeklyScheduleResponse.builder()
                .theatreId(theatre.getTheatreId())
                .theatreName(theatre.getTheatreName())
                .scheduleId(schedule.getScheduleId())
                .fromDate(schedule.getFromDate())
                .toDate(schedule.getToDate())
                .scheduleStatus(schedule.getScheduleStatus().name())
                .days(days)
                .build();
    }
}
