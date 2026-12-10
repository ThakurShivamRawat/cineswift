package com.cineswift.booking.internal.service;

import com.cineswift.booking.api.exception.ShowPricingMissingException;
import com.cineswift.booking.api.model.ShowInventoryStatus;
import com.cineswift.booking.internal.entity.ShowInventory;
import com.cineswift.booking.internal.redis.InventoryCacheEvictor;
import com.cineswift.common.exception.ConflictException;
import com.cineswift.movie.api.dto.MovieReleaseResponse;
import com.cineswift.movie.api.dto.MovieResponse;
import com.cineswift.movie.api.dto.ProjectionResponse;
import com.cineswift.movie.api.model.MovieReleaseStatus;
import com.cineswift.movie.api.model.MovieStatus;
import com.cineswift.movie.api.model.ProjectionStatus;
import com.cineswift.movie.api.service.MovieReleaseService;
import com.cineswift.movie.api.service.MovieService;
import com.cineswift.movie.api.service.ProjectionService;
import com.cineswift.show.api.dto.ShowResponse;
import com.cineswift.show.api.service.ShowService;
import com.cineswift.theatre.api.dto.AuditoriumResponse;
import com.cineswift.theatre.api.dto.SeatResponse;
import com.cineswift.theatre.api.dto.SectionResponse;
import com.cineswift.theatre.api.model.AuditoriumStatus;
import com.cineswift.theatre.api.model.SeatStatus;
import com.cineswift.theatre.api.model.SectionStatus;
import com.cineswift.theatre.api.service.AuditoriumService;
import com.cineswift.theatre.api.service.SeatService;
import com.cineswift.theatre.api.service.SectionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Shared package helper centralizing parent-status resolution for {@link ShowInventory},
 * eligible section pricing completeness validation, and post-commit cache eviction.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ShowInventoryStatusHelper {

    private final ObjectProvider<ShowService> showServiceProvider;
    private final AuditoriumService auditoriumService;
    private final SectionService sectionService;
    private final SeatService seatService;
    private final MovieService movieService;
    private final MovieReleaseService movieReleaseService;
    private final ProjectionService projectionService;
    private final InventoryCacheEvictor inventoryCacheEvictor;

    /**
     * Resolves whether each seat should return to AVAILABLE or INACTIVE based on
     * current Auditorium, Section, and Seat statuses.
     */
    public Map<Long, ShowInventoryStatus> resolveRestorableStatuses(Long showId) {
        ShowService showService = showServiceProvider.getIfAvailable();
        if (showService == null) {
            return Map.of();
        }
        Optional<ShowResponse> showOpt = showService.findHistoricalShowById(showId);
        if (showOpt.isEmpty()) {
            return Map.of();
        }
        return resolveRestorableStatusesForAuditorium(showOpt.get().getAuditoriumId());
    }

    public Map<Long, ShowInventoryStatus> resolveRestorableStatusesForAuditorium(Long auditoriumId) {
        AuditoriumResponse auditorium = auditoriumService.getAuditorium(auditoriumId);
        boolean auditoriumActive = auditorium.getAuditoriumStatus() == AuditoriumStatus.ACTIVE;

        List<SectionResponse> sections = sectionService.getSectionsByAuditorium(auditoriumId);
        Map<Long, ShowInventoryStatus> statusesBySeatId = new java.util.HashMap<>();
        for (SectionResponse section : sections) {
            boolean sectionActive = section.getSectionStatus() == SectionStatus.ACTIVE;
            List<SeatResponse> seats = seatService.getSeatsBySection(section.getSectionId());
            for (SeatResponse seat : seats) {
                boolean seatActive = seat.getSeatStatus() == SeatStatus.ACTIVE;
                ShowInventoryStatus targetStatus = (auditoriumActive && sectionActive && seatActive)
                        ? ShowInventoryStatus.AVAILABLE
                        : ShowInventoryStatus.INACTIVE;
                statusesBySeatId.put(seat.getSeatId(), targetStatus);
            }
        }
        return statusesBySeatId;
    }

    public void releaseInventoryRowsRespectingParentStatus(Long showId, List<ShowInventory> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        Map<Long, ShowInventoryStatus> targetStatuses = resolveRestorableStatuses(showId);
        for (ShowInventory row : rows) {
            if (row.getStatus() == ShowInventoryStatus.HELD || row.getStatus() == ShowInventoryStatus.BOOKED) {
                ShowInventoryStatus resolved = targetStatuses.getOrDefault(row.getSeatId(), ShowInventoryStatus.INACTIVE);
                row.setStatus(resolved);
                row.setHoldId(null);
                row.setHeldByUserId(null);
                row.setHoldExpiresAt(null);
            }
        }
    }

    /**
     * Eligible sections for pricing are ACTIVE sections that contain at least one ACTIVE physical seat.
     */
    public Set<Long> getEligibleSectionIds(Long auditoriumId) {
        List<SectionResponse> sections = sectionService.getSectionsByAuditorium(auditoriumId);
        Set<Long> eligibleIds = new HashSet<>();
        for (SectionResponse section : sections) {
            if (section.getSectionStatus() != SectionStatus.ACTIVE) {
                continue;
            }
            boolean hasActiveSeat = seatService.getSeatsBySection(section.getSectionId()).stream()
                    .anyMatch(seat -> seat.getSeatStatus() == SeatStatus.ACTIVE);
            if (hasActiveSeat) {
                eligibleIds.add(section.getSectionId());
            }
        }
        return eligibleIds;
    }

    public Map<Long, SectionResponse> getAuditoriumSectionMap(Long auditoriumId) {
        return sectionService.getSectionsByAuditorium(auditoriumId).stream()
                .collect(Collectors.toMap(SectionResponse::getSectionId, Function.identity()));
    }

    public void ensureAllEligibleSectionsPriced(
            Long showId,
            Long auditoriumId,
            Map<Long, BigDecimal> sectionPriceMap) {
        Set<Long> eligibleSectionIds = getEligibleSectionIds(auditoriumId);
        for (Long eligibleSectionId : eligibleSectionIds) {
            BigDecimal price = sectionPriceMap.get(eligibleSectionId);
            if (price == null || price.compareTo(BigDecimal.ZERO) <= 0) {
                throw new ShowPricingMissingException(
                        "Pricing not configured for active section " + eligibleSectionId + " in show " + showId);
            }
        }
    }

    public void validateActiveMovieAndProjection(ShowResponse show) {
        MovieResponse movie = movieService.getMovieById(show.getMovieId());
        if (movie.getMovieStatus() != MovieStatus.ACTIVE) {
            throw new ConflictException("Movie " + show.getMovieId() + " is not ACTIVE (status: " + movie.getMovieStatus() + ")");
        }
        MovieReleaseResponse release = movieReleaseService.getMovieRelease(show.getMovieId(), show.getMovieReleaseId());
        if (release.getReleaseStatus() != MovieReleaseStatus.ACTIVE) {
            throw new ConflictException("Movie release " + show.getMovieReleaseId() + " is not ACTIVE (status: " + release.getReleaseStatus() + ")");
        }
        ProjectionResponse projection = projectionService.getProjectionById(show.getProjectionId());
        if (projection.getProjectionStatus() != ProjectionStatus.ACTIVE) {
            throw new ConflictException("Projection " + show.getProjectionId() + " is not ACTIVE (status: " + projection.getProjectionStatus() + ")");
        }
    }

    public void registerAfterCommitCacheEviction(Long showId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    try {
                        inventoryCacheEvictor.evict(showId);
                    } catch (Exception e) {
                        log.warn("Post-commit cache eviction failed for show {}: {}", showId, e.getMessage());
                    }
                }
            });
        }
    }
}
