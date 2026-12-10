package com.cineswift.booking.internal.listener;

import com.cineswift.booking.api.model.ShowInventoryStatus;
import com.cineswift.booking.internal.entity.ShowInventory;
import com.cineswift.booking.internal.repository.ShowInventoryRepository;
import com.cineswift.booking.internal.service.ShowInventoryStatusHelper;
import com.cineswift.show.api.dto.ShowResponse;
import com.cineswift.show.api.model.ShowStatus;
import com.cineswift.show.api.service.ShowService;
import com.cineswift.theatre.api.spi.TheatreInventorySyncHandler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Synchronously updates {@code show_inventory} rows in-transaction (while caller holds Auditorium lock)
 * when physical Sections or Seats are deactivated or reactivated, and registers post-commit cache eviction.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class BookingTheatreInventorySyncHandler implements TheatreInventorySyncHandler {

    private final ObjectProvider<ShowService> showServiceProvider;
    private final ShowInventoryRepository showInventoryRepository;
    private final ObjectProvider<ShowInventoryStatusHelper> inventoryStatusHelperProvider;

    @Override
    public void onSectionDeactivated(Long auditoriumId, Long sectionId, List<Long> seatIds) {
        syncDeactivatedSeats(auditoriumId, seatIds);
    }

    @Override
    public void onSectionReactivated(Long auditoriumId, Long sectionId, List<Long> seatIds) {
        syncReactivatedSeats(auditoriumId, seatIds);
    }

    @Override
    public void onSeatDeactivated(Long auditoriumId, Long seatId) {
        if (seatId != null) {
            syncDeactivatedSeats(auditoriumId, List.of(seatId));
        }
    }

    @Override
    public void onSeatReactivated(Long auditoriumId, Long seatId) {
        if (seatId != null) {
            syncReactivatedSeats(auditoriumId, List.of(seatId));
        }
    }

    private void syncDeactivatedSeats(Long auditoriumId, List<Long> seatIds) {
        if (auditoriumId == null || seatIds == null || seatIds.isEmpty()) {
            return;
        }
        Set<Long> deactivatedSeatSet = new HashSet<>(seatIds);
        List<Long> scheduledShowIds = getScheduledShowIdsAscending(auditoriumId);
        if (scheduledShowIds.isEmpty()) {
            return;
        }

        ShowInventoryStatusHelper helper = inventoryStatusHelperProvider.getObject();
        Map<Long, ShowInventoryStatus> restorableStatuses = helper.resolveRestorableStatusesForAuditorium(auditoriumId);

        for (Long showId : scheduledShowIds) {
            ShowService ss = showServiceProvider.getIfAvailable();
            if (ss != null) {
                ss.lockShowForHoldAcquisition(showId);
            }
            List<ShowInventory> showRows = showInventoryRepository.findByShowIdOrderBySeatIdAscForUpdate(showId);

            // Collect hold IDs held on any deactivated seat so whole hold groups are released cleanly
            Set<String> affectedHoldIds = new HashSet<>();
            for (ShowInventory row : showRows) {
                if (deactivatedSeatSet.contains(row.getSeatId())
                        && row.getStatus() == ShowInventoryStatus.HELD
                        && row.getHoldId() != null) {
                    affectedHoldIds.add(row.getHoldId());
                }
            }

            List<ShowInventory> modifiedRows = new ArrayList<>();
            for (ShowInventory row : showRows) {
                if (row.getStatus() == ShowInventoryStatus.BOOKED) {
                    continue;
                }
                if (deactivatedSeatSet.contains(row.getSeatId())) {
                    if (row.getStatus() != ShowInventoryStatus.INACTIVE) {
                        row.setStatus(ShowInventoryStatus.INACTIVE);
                        row.setHoldId(null);
                        row.setHeldByUserId(null);
                        row.setHoldExpiresAt(null);
                        modifiedRows.add(row);
                    }
                } else if (row.getStatus() == ShowInventoryStatus.HELD
                        && row.getHoldId() != null
                        && affectedHoldIds.contains(row.getHoldId())) {
                    ShowInventoryStatus targetStatus = restorableStatuses.getOrDefault(row.getSeatId(), ShowInventoryStatus.AVAILABLE);
                    row.setStatus(targetStatus);
                    row.setHoldId(null);
                    row.setHeldByUserId(null);
                    row.setHoldExpiresAt(null);
                    modifiedRows.add(row);
                }
            }

            if (!modifiedRows.isEmpty()) {
                showInventoryRepository.saveAll(modifiedRows);
                helper.registerAfterCommitCacheEviction(showId);
                log.info("Deactivation sync updated {} inventory rows for show {} (released {} hold groups)",
                        modifiedRows.size(), showId, affectedHoldIds.size());
            }
        }
    }

    private void syncReactivatedSeats(Long auditoriumId, List<Long> seatIds) {
        if (auditoriumId == null || seatIds == null || seatIds.isEmpty()) {
            return;
        }
        Set<Long> reactivatedSeatSet = new HashSet<>(seatIds);
        List<Long> scheduledShowIds = getScheduledShowIdsAscending(auditoriumId);
        if (scheduledShowIds.isEmpty()) {
            return;
        }

        ShowInventoryStatusHelper helper = inventoryStatusHelperProvider.getObject();
        Map<Long, ShowInventoryStatus> restorableStatuses = helper.resolveRestorableStatusesForAuditorium(auditoriumId);

        for (Long showId : scheduledShowIds) {
            ShowService ss = showServiceProvider.getIfAvailable();
            if (ss != null) {
                ss.lockShowForHoldAcquisition(showId);
            }
            List<ShowInventory> showRows = showInventoryRepository.findByShowIdAndSeatIdInForUpdate(
                    showId, reactivatedSeatSet.stream().sorted().toList());

            List<ShowInventory> modifiedRows = new ArrayList<>();
            for (ShowInventory row : showRows) {
                if (row.getStatus() == ShowInventoryStatus.INACTIVE
                        && restorableStatuses.get(row.getSeatId()) == ShowInventoryStatus.AVAILABLE) {
                    row.setStatus(ShowInventoryStatus.AVAILABLE);
                    row.setHoldId(null);
                    row.setHeldByUserId(null);
                    row.setHoldExpiresAt(null);
                    modifiedRows.add(row);
                }
            }

            if (!modifiedRows.isEmpty()) {
                showInventoryRepository.saveAll(modifiedRows);
                helper.registerAfterCommitCacheEviction(showId);
                log.info("Reactivation sync restored {} inventory rows to AVAILABLE for show {}",
                        modifiedRows.size(), showId);
            }
        }
    }

    private List<Long> getScheduledShowIdsAscending(Long auditoriumId) {
        ShowService ss = showServiceProvider.getIfAvailable();
        if (ss == null) {
            return List.of();
        }
        List<Long> allShowIds = ss.findShowIdsByAuditoriumIds(List.of(auditoriumId));
        if (allShowIds == null || allShowIds.isEmpty()) {
            return List.of();
        }
        return allShowIds.stream()
                .distinct()
                .sorted()
                .filter(id -> ss.findHistoricalShowById(id)
                        .map(ShowResponse::getShowStatus)
                        .filter(status -> status == ShowStatus.SCHEDULED)
                        .isPresent())
                .toList();
    }
}
