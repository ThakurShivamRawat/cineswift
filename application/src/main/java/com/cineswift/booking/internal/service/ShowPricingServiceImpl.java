package com.cineswift.booking.internal.service;

import com.cineswift.booking.api.dto.pricing.ReplaceShowPricingRequest;
import com.cineswift.booking.api.dto.pricing.SectionPriceItemRequest;
import com.cineswift.booking.api.dto.pricing.ShowSectionPriceResponse;
import com.cineswift.booking.api.service.ShowPricingService;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
import com.cineswift.booking.internal.repository.ShowSectionPriceRepository;
import com.cineswift.common.exception.ConflictException;
import com.cineswift.schedule.api.dto.ScheduleResponse;
import com.cineswift.schedule.api.service.ScheduleService;
import com.cineswift.show.api.dto.ShowResponse;
import com.cineswift.show.api.model.ShowStatus;
import com.cineswift.show.api.service.ShowService;
import com.cineswift.theatre.api.dto.SeatResponse;
import com.cineswift.theatre.api.dto.SectionResponse;
import com.cineswift.theatre.api.model.SeatStatus;
import com.cineswift.theatre.api.model.SectionStatus;
import com.cineswift.theatre.api.service.SeatService;
import com.cineswift.theatre.api.service.SectionService;
import com.cineswift.theatre.api.service.TheatreService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.cineswift.booking.internal.redis.InventoryCacheEvictor;
import com.cineswift.booking.internal.repository.ShowInventoryRepository;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ShowPricingServiceImpl implements ShowPricingService {

    private final ShowSectionPriceRepository showSectionPriceRepository;
    private final ShowService showService;
    private final ScheduleService scheduleService;
    private final TheatreService theatreService;
    private final SectionService sectionService;
    private final SeatService seatService;
    private final ShowInventoryRepository showInventoryRepository;
    private final InventoryCacheEvictor inventoryCacheEvictor;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public List<ShowSectionPriceResponse> getShowPricing(Long showId) {
        ShowResponse show = showService.getShowById(showId);
        List<SectionResponse> sections = sectionService.getSectionsByAuditorium(show.getAuditoriumId());
        Map<Long, String> sectionNames = sections.stream()
                .collect(Collectors.toMap(SectionResponse::getSectionId, SectionResponse::getSectionName));

        List<ShowSectionPrice> prices = showSectionPriceRepository.findByShowIdOrderBySectionIdAsc(showId);
        return toResponses(prices, sectionNames);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public List<ShowSectionPriceResponse> replaceShowPricing(
            Long showId,
            ReplaceShowPricingRequest request,
            Long authenticatedUserId,
            boolean isAdmin) {

        if (request == null || request.getSections() == null || request.getSections().isEmpty()) {
            throw new IllegalArgumentException("At least one section price entry is required");
        }

        // 1. Transaction-scoped row lock on shows table (FOR UPDATE)
        ShowResponse show = showService.lockShowForPricing(showId);

        // 2. Validate show status is SCHEDULED
        if (show.getShowStatus() != ShowStatus.SCHEDULED) {
            throw new ConflictException(String.format(
                    "Cannot update pricing for show %d because it is %s", showId, show.getShowStatus()));
        }

        // 3. Authorization check via Theatre management
        ScheduleResponse schedule = scheduleService.getScheduleById(show.getScheduleId());
        theatreService.getManagementTheatre(schedule.getTheatreId(), authenticatedUserId, isAdmin);

        // 4. Validate submitted sections against show's auditorium & eligibility (ACTIVE + >= 1 ACTIVE seat)
        List<SectionResponse> auditoriumSections = sectionService.getSectionsByAuditorium(show.getAuditoriumId());
        if (auditoriumSections.isEmpty()) {
            throw new IllegalStateException(String.format(
                    "Auditorium %d has no configured sections", show.getAuditoriumId()));
        }

        Map<Long, SectionResponse> sectionsById = auditoriumSections.stream()
                .collect(Collectors.toMap(SectionResponse::getSectionId, Function.identity()));
        Map<Long, String> sectionNames = auditoriumSections.stream()
                .collect(Collectors.toMap(SectionResponse::getSectionId, SectionResponse::getSectionName));

        Set<Long> suppliedSectionIds = new HashSet<>();
        for (SectionPriceItemRequest item : request.getSections()) {
            if (!suppliedSectionIds.add(item.getSectionId())) {
                throw new IllegalArgumentException(String.format(
                        "Duplicate section ID %d in pricing request", item.getSectionId()));
            }
            SectionResponse section = sectionsById.get(item.getSectionId());
            if (section == null) {
                throw new IllegalArgumentException(String.format(
                        "Section ID %d does not belong to auditorium %d", item.getSectionId(), show.getAuditoriumId()));
            }
        }
        for (SectionPriceItemRequest item : request.getSections()) {
            SectionResponse section = sectionsById.get(item.getSectionId());
            if (section.getSectionStatus() != SectionStatus.ACTIVE) {
                throw new ConflictException(String.format(
                        "Cannot configure pricing for inactive or deleted section %d (status: %s)",
                        section.getSectionId(), section.getSectionStatus()));
            }
            List<SeatResponse> sectionSeats = seatService.getSeatsBySection(section.getSectionId());
            boolean hasActiveSeat = sectionSeats.stream().anyMatch(s -> s.getSeatStatus() == SeatStatus.ACTIVE);
            if (!hasActiveSeat) {
                throw new ConflictException(String.format(
                        "Cannot configure pricing for section %d because it has no ACTIVE physical seats",
                        section.getSectionId()));
            }
        }

        // 5. Partial Upsert: reject only when changing/setting price for a section that currently has active unexpired HELD seats.
        //    CONFIRMED and PENDING_PAYMENT bookings are permitted (BookingSeat.price snapshots remain permanently fixed).
        Instant now = Instant.now(effectiveClock());
        Map<Long, ShowSectionPrice> existingBySection = showSectionPriceRepository.findByShowIdOrderBySectionIdAsc(showId).stream()
                .collect(Collectors.toMap(ShowSectionPrice::getSectionId, Function.identity(), (a, b) -> a, HashMap::new));

        List<ShowSectionPrice> toSave = new ArrayList<>();
        for (SectionPriceItemRequest item : request.getSections()) {
            ShowSectionPrice existing = existingBySection.get(item.getSectionId());
            boolean priceAddedOrChanged = existing == null || existing.getPrice().compareTo(item.getPrice()) != 0;

            if (priceAddedOrChanged && showInventoryRepository.existsActiveHoldsForShowAndSection(showId, item.getSectionId(), now)) {
                throw new ConflictException(String.format(
                        "Cannot update pricing for section %d while active seat holds exist in that section",
                        item.getSectionId()));
            }

            if (existing == null) {
                toSave.add(ShowSectionPrice.builder()
                        .showId(showId)
                        .sectionId(item.getSectionId())
                        .price(item.getPrice())
                        .build());
            } else if (priceAddedOrChanged) {
                existing.setPrice(item.getPrice());
                toSave.add(existing);
            }
        }

        if (!toSave.isEmpty()) {
            showSectionPriceRepository.saveAll(toSave);
            showSectionPriceRepository.flush();
        }

        log.info("Successfully upserted {} pricing sections for show {}", toSave.size(), showId);

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    inventoryCacheEvictor.evict(showId);
                }
            });
        }

        List<ShowSectionPrice> allCurrentPrices = showSectionPriceRepository.findByShowIdOrderBySectionIdAsc(showId);
        return toResponses(allCurrentPrices, sectionNames);
    }

    private List<ShowSectionPriceResponse> toResponses(List<ShowSectionPrice> prices, Map<Long, String> sectionNames) {
        return prices.stream()
                .sorted(Comparator.comparing(ShowSectionPrice::getSectionId))
                .map(p -> ShowSectionPriceResponse.builder()
                        .priceId(p.getPriceId())
                        .showId(p.getShowId())
                        .sectionId(p.getSectionId())
                        .sectionName(sectionNames.get(p.getSectionId()))
                        .price(p.getPrice())
                        .createdAt(p.getCreatedAt())
                        .updatedAt(p.getUpdatedAt())
                        .build())
                .toList();
    }

    private Clock effectiveClock() {
        return clock != null ? clock : Clock.system(ZoneId.of("Asia/Kolkata"));
    }
}

