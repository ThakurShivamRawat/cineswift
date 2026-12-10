package com.cineswift.booking.internal.service;

import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.api.model.ShowInventoryStatus;
import com.cineswift.booking.internal.entity.ShowInventory;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
import com.cineswift.booking.internal.redis.InventoryCacheEvictor;
import com.cineswift.booking.internal.repository.BookingRepository;
import com.cineswift.booking.internal.repository.ShowInventoryRepository;
import com.cineswift.booking.internal.repository.ShowSectionPriceRepository;
import com.cineswift.common.exception.ConflictException;
import com.cineswift.show.api.spi.ShowInventoryProvisioner;
import com.cineswift.theatre.api.dto.SeatResponse;
import com.cineswift.theatre.api.dto.SectionResponse;
import com.cineswift.theatre.api.model.SeatStatus;
import com.cineswift.theatre.api.model.SectionStatus;
import com.cineswift.theatre.api.service.SeatService;
import com.cineswift.theatre.api.service.SectionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ShowInventoryProvisionerImpl implements ShowInventoryProvisioner {

    private final ShowInventoryRepository showInventoryRepository;
    private final SectionService sectionService;
    private final SeatService seatService;
    private final BookingRepository bookingRepository;
    private final com.cineswift.booking.internal.repository.BookingSeatRepository bookingSeatRepository;
    private final ShowSectionPriceRepository showSectionPriceRepository;
    private final InventoryCacheEvictor inventoryCacheEvictor;
    private final Clock clock;

    @Override
    @Transactional
    public void provisionInventoryForShow(Long showId, Long auditoriumId) {
        if (showId == null || auditoriumId == null) {
            throw new IllegalArgumentException("Show ID and Auditorium ID must not be null");
        }

        List<SectionResponse> sections = sectionService.getSectionsByAuditorium(auditoriumId).stream()
                .filter(s -> s.getSectionStatus() != SectionStatus.DELETED)
                .toList();

        Instant now = Instant.now(effectiveClock());
        List<ShowInventory> inventoryList = new ArrayList<>();
        for (SectionResponse section : sections) {
            boolean sectionActive = section.getSectionStatus() == SectionStatus.ACTIVE;
            List<SeatResponse> sectionSeats = seatService.getSeatsBySection(section.getSectionId()).stream()
                    .filter(st -> st.getSeatStatus() != SeatStatus.DELETED)
                    .toList();
            for (SeatResponse seat : sectionSeats) {
                ShowInventoryStatus status = (sectionActive && seat.getSeatStatus() == SeatStatus.ACTIVE)
                        ? ShowInventoryStatus.AVAILABLE
                        : ShowInventoryStatus.INACTIVE;
                inventoryList.add(ShowInventory.builder()
                        .showId(showId)
                        .seatId(seat.getSeatId())
                        .status(status)
                        .version(0L)
                        .createdAt(now)
                        .updatedAt(now)
                        .build());
            }
        }

        if (inventoryList.isEmpty()) {
            throw new ConflictException(String.format(
                    "Cannot provision inventory for show %d: auditorium %d has no physical seats", showId, auditoriumId));
        }

        showInventoryRepository.saveAll(inventoryList);
        log.info("Provisioned {} inventory seats for show {} in auditorium {}",
                inventoryList.size(), showId, auditoriumId);
    }

    @Override
    @Transactional
    public void deprovisionInventoryForShow(Long showId) {
        if (showId == null) {
            throw new IllegalArgumentException("Show ID must not be null");
        }

        if (bookingSeatRepository.existsByShowId(showId)) {
            throw new ConflictException(String.format(
                    "Cannot deprovision inventory for show %d because historical booking records exist", showId));
        }

        if (bookingRepository.existsByShowIdAndBookingStatus(showId, BookingStatus.CONFIRMED)) {
            throw new ConflictException(String.format(
                    "Cannot deprovision inventory for show %d because confirmed bookings exist", showId));
        }

        showInventoryRepository.deleteByShowId(showId);
        log.info("Deprovisioned inventory for show {}", showId);
    }

    @Override
    @Transactional
    public void rebuildInventoryForShow(Long showId, Long newAuditoriumId) {
        if (showId == null || newAuditoriumId == null) {
            throw new IllegalArgumentException("Show ID and new Auditorium ID must not be null");
        }

        if (bookingSeatRepository.existsByShowId(showId)) {
            throw new ConflictException(String.format(
                    "Cannot rebuild inventory for show %d because historical booking records exist", showId));
        }

        if (bookingRepository.existsByShowIdAndBookingStatus(showId, BookingStatus.CONFIRMED)) {
            throw new ConflictException(String.format(
                    "Cannot rebuild inventory for show %d because confirmed bookings exist", showId));
        }

        if (showInventoryRepository.existsActiveHoldsForShow(showId, Instant.now(effectiveClock()))) {
            throw new ConflictException(String.format(
                    "Cannot rebuild inventory for show %d because active seat holds exist", showId));
        }

        showInventoryRepository.deleteByShowId(showId);
        showInventoryRepository.flush();

        // Remove pricing rows attached to sections outside the target auditorium (or non-ACTIVE target sections)
        Set<Long> targetActiveSectionIds = sectionService.getSectionsByAuditorium(newAuditoriumId).stream()
                .filter(s -> s.getSectionStatus() == SectionStatus.ACTIVE)
                .map(SectionResponse::getSectionId)
                .collect(Collectors.toSet());
        List<ShowSectionPrice> obsoletePrices = showSectionPriceRepository.findByShowId(showId).stream()
                .filter(p -> !targetActiveSectionIds.contains(p.getSectionId()))
                .toList();
        if (!obsoletePrices.isEmpty()) {
            showSectionPriceRepository.deleteAll(obsoletePrices);
            showSectionPriceRepository.flush();
        }

        provisionInventoryForShow(showId, newAuditoriumId);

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
        log.info("Rebuilt inventory for show {} for new auditorium {} (purged {} obsolete pricing rows)",
                showId, newAuditoriumId, obsoletePrices.size());
    }

    private Clock effectiveClock() {
        return clock != null ? clock : Clock.system(ZoneId.of("Asia/Kolkata"));
    }
}

