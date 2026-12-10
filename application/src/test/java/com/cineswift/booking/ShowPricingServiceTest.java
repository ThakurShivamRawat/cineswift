package com.cineswift.booking;

import com.cineswift.booking.api.dto.pricing.ReplaceShowPricingRequest;
import com.cineswift.booking.api.dto.pricing.SectionPriceItemRequest;
import com.cineswift.booking.api.dto.pricing.ShowSectionPriceResponse;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
import com.cineswift.booking.internal.redis.InventoryCacheEvictor;
import com.cineswift.booking.internal.repository.ShowInventoryRepository;
import com.cineswift.booking.internal.repository.ShowSectionPriceRepository;
import com.cineswift.booking.internal.service.ShowPricingServiceImpl;
import com.cineswift.common.exception.ConflictException;
import com.cineswift.schedule.api.dto.ScheduleResponse;
import com.cineswift.schedule.api.service.ScheduleService;
import com.cineswift.show.api.dto.ShowResponse;
import com.cineswift.show.api.exception.ShowNotFoundException;
import com.cineswift.show.api.model.ShowStatus;
import com.cineswift.show.api.service.ShowService;
import com.cineswift.theatre.api.dto.SeatResponse;
import com.cineswift.theatre.api.dto.SectionResponse;
import com.cineswift.theatre.api.dto.TheatreManagementResponse;
import com.cineswift.theatre.api.exception.TheatreAccessDeniedException;
import com.cineswift.theatre.api.model.SeatStatus;
import com.cineswift.theatre.api.model.SectionStatus;
import com.cineswift.theatre.api.service.SeatService;
import com.cineswift.theatre.api.service.SectionService;
import com.cineswift.theatre.api.service.TheatreService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ShowPricingServiceTest {

    @Mock
    private ShowSectionPriceRepository showSectionPriceRepository;

    @Mock
    private ShowService showService;

    @Mock
    private ScheduleService scheduleService;

    @Mock
    private TheatreService theatreService;

    @Mock
    private SectionService sectionService;

    @Mock
    private SeatService seatService;

    @Mock
    private ShowInventoryRepository showInventoryRepository;

    @Mock
    private InventoryCacheEvictor inventoryCacheEvictor;

    private static final Instant FIXED_INSTANT = Instant.parse("2026-10-10T04:30:00Z");

    @Mock
    private Clock clock;

    @InjectMocks
    private ShowPricingServiceImpl showPricingService;

    @BeforeEach
    void setUpClock() {
        lenient().when(clock.instant()).thenReturn(FIXED_INSTANT);
    }

    @Test
    @DisplayName("getShowPricing: returns pricing mapped with section names")
    void getShowPricing_success() {
        Long showId = 100L;
        Long auditoriumId = 10L;

        ShowResponse show = ShowResponse.builder()
                .showId(showId)
                .auditoriumId(auditoriumId)
                .build();
        when(showService.getShowById(showId)).thenReturn(show);

        List<SectionResponse> sections = List.of(
                SectionResponse.builder().sectionId(1L).sectionName("Balcony").build(),
                SectionResponse.builder().sectionId(2L).sectionName("Stalls").build()
        );
        when(sectionService.getSectionsByAuditorium(auditoriumId)).thenReturn(sections);

        Instant now = Instant.now();
        List<ShowSectionPrice> prices = List.of(
                ShowSectionPrice.builder().priceId(101L).showId(showId).sectionId(1L).price(new BigDecimal("300.00")).createdAt(now).updatedAt(now).build(),
                ShowSectionPrice.builder().priceId(102L).showId(showId).sectionId(2L).price(new BigDecimal("200.00")).createdAt(now).updatedAt(now).build()
        );
        when(showSectionPriceRepository.findByShowIdOrderBySectionIdAsc(showId)).thenReturn(prices);

        List<ShowSectionPriceResponse> result = showPricingService.getShowPricing(showId);

        assertThat(result).hasSize(2);
        assertThat(result.get(0).getSectionName()).isEqualTo("Balcony");
        assertThat(result.get(0).getPrice()).isEqualByComparingTo("300.00");
        assertThat(result.get(1).getSectionName()).isEqualTo("Stalls");
        assertThat(result.get(1).getPrice()).isEqualByComparingTo("200.00");
    }

    @Test
    @DisplayName("getShowPricing: throws ShowNotFoundException when show does not exist")
    void getShowPricing_showNotFound() {
        Long showId = 999L;
        when(showService.getShowById(showId)).thenThrow(new ShowNotFoundException(showId));

        assertThatThrownBy(() -> showPricingService.getShowPricing(showId))
                .isInstanceOf(ShowNotFoundException.class);
    }

    @Test
    @DisplayName("replaceShowPricing: successfully upserts section prices for scheduled show")
    void replaceShowPricing_success() {
        Long showId = 100L;
        Long scheduleId = 50L;
        Long theatreId = 5L;
        Long auditoriumId = 10L;
        Long userId = 42L;

        ShowResponse lockedShow = ShowResponse.builder()
                .showId(showId)
                .scheduleId(scheduleId)
                .auditoriumId(auditoriumId)
                .showStatus(ShowStatus.SCHEDULED)
                .build();
        when(showService.lockShowForPricing(showId)).thenReturn(lockedShow);

        ScheduleResponse schedule = ScheduleResponse.builder()
                .scheduleId(scheduleId)
                .theatreId(theatreId)
                .build();
        when(scheduleService.getScheduleById(scheduleId)).thenReturn(schedule);

        when(theatreService.getManagementTheatre(theatreId, userId, false))
                .thenReturn(TheatreManagementResponse.builder().theatreId(theatreId).build());

        List<SectionResponse> sections = List.of(
                SectionResponse.builder().sectionId(1L).sectionName("Balcony").sectionStatus(SectionStatus.ACTIVE).build(),
                SectionResponse.builder().sectionId(2L).sectionName("Stalls").sectionStatus(SectionStatus.ACTIVE).build()
        );
        when(sectionService.getSectionsByAuditorium(auditoriumId)).thenReturn(sections);
        when(seatService.getSeatsBySection(1L)).thenReturn(List.of(SeatResponse.builder().seatId(11L).seatStatus(SeatStatus.ACTIVE).build()));
        when(seatService.getSeatsBySection(2L)).thenReturn(List.of(SeatResponse.builder().seatId(21L).seatStatus(SeatStatus.ACTIVE).build()));

        when(showInventoryRepository.existsActiveHoldsForShowAndSection(eq(showId), eq(1L), any())).thenReturn(false);
        when(showInventoryRepository.existsActiveHoldsForShowAndSection(eq(showId), eq(2L), any())).thenReturn(false);

        List<ShowSectionPrice> savedList = List.of(
                ShowSectionPrice.builder().priceId(101L).showId(showId).sectionId(1L).price(new BigDecimal("350.00"))
                        .createdAt(Instant.now()).updatedAt(Instant.now()).build(),
                ShowSectionPrice.builder().priceId(102L).showId(showId).sectionId(2L).price(new BigDecimal("250.00"))
                        .createdAt(Instant.now()).updatedAt(Instant.now()).build()
        );
        when(showSectionPriceRepository.findByShowIdOrderBySectionIdAsc(showId))
                .thenReturn(List.of())
                .thenReturn(savedList);
        when(showSectionPriceRepository.saveAll(anyList())).thenReturn(savedList);

        ReplaceShowPricingRequest request = ReplaceShowPricingRequest.builder()
                .sections(List.of(
                    SectionPriceItemRequest.builder().sectionId(1L).price(new BigDecimal("350.00")).build(),
                    SectionPriceItemRequest.builder().sectionId(2L).price(new BigDecimal("250.00")).build()
                ))
                .build();

        List<ShowSectionPriceResponse> result = showPricingService.replaceShowPricing(showId, request, userId, false);

        assertThat(result).hasSize(2);
        assertThat(result.get(0).getSectionId()).isEqualTo(1L);
        assertThat(result.get(0).getSectionName()).isEqualTo("Balcony");
        assertThat(result.get(0).getPrice()).isEqualByComparingTo("350.00");
        assertThat(result.get(1).getSectionId()).isEqualTo(2L);
        assertThat(result.get(1).getSectionName()).isEqualTo("Stalls");
        assertThat(result.get(1).getPrice()).isEqualByComparingTo("250.00");

        verify(showService).lockShowForPricing(showId);
        verify(showSectionPriceRepository).saveAll(anyList());
        verify(showSectionPriceRepository).flush();
    }

    @Test
    @DisplayName("replaceShowPricing: rejects when active holds exist in updated section with ConflictException")
    void replaceShowPricing_activeHoldsExist_throwsConflict() {
        Long showId = 100L;
        Long scheduleId = 50L;
        Long theatreId = 5L;
        Long auditoriumId = 10L;
        ShowResponse lockedShow = ShowResponse.builder()
                .showId(showId)
                .scheduleId(scheduleId)
                .auditoriumId(auditoriumId)
                .showStatus(ShowStatus.SCHEDULED)
                .build();
        when(showService.lockShowForPricing(showId)).thenReturn(lockedShow);
        when(scheduleService.getScheduleById(scheduleId)).thenReturn(ScheduleResponse.builder().theatreId(theatreId).build());
        when(theatreService.getManagementTheatre(theatreId, 42L, false)).thenReturn(TheatreManagementResponse.builder().build());
        when(sectionService.getSectionsByAuditorium(auditoriumId)).thenReturn(List.of(
                SectionResponse.builder().sectionId(1L).sectionName("Balcony").sectionStatus(SectionStatus.ACTIVE).build()
        ));
        when(seatService.getSeatsBySection(1L)).thenReturn(List.of(
                SeatResponse.builder().seatId(11L).seatStatus(SeatStatus.ACTIVE).build()
        ));
        when(showSectionPriceRepository.findByShowIdOrderBySectionIdAsc(showId)).thenReturn(List.of());
        when(showInventoryRepository.existsActiveHoldsForShowAndSection(eq(showId), eq(1L), any())).thenReturn(true);

        ReplaceShowPricingRequest request = ReplaceShowPricingRequest.builder()
                .sections(List.of(SectionPriceItemRequest.builder().sectionId(1L).price(new BigDecimal("350.00")).build()))
                .build();

        assertThatThrownBy(() -> showPricingService.replaceShowPricing(showId, request, 42L, false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("active seat holds exist in that section");
    }

    @Test
    @DisplayName("replaceShowPricing: allows partial section update while preserving untouched sections")
    void replaceShowPricing_partialUpdate_preservesUntouchedSections() {
        Long showId = 100L;
        Long scheduleId = 50L;
        Long theatreId = 5L;
        Long auditoriumId = 10L;
        ShowResponse lockedShow = ShowResponse.builder()
                .showId(showId)
                .scheduleId(scheduleId)
                .auditoriumId(auditoriumId)
                .showStatus(ShowStatus.SCHEDULED)
                .build();
        when(showService.lockShowForPricing(showId)).thenReturn(lockedShow);
        when(scheduleService.getScheduleById(scheduleId)).thenReturn(ScheduleResponse.builder().theatreId(theatreId).build());
        when(theatreService.getManagementTheatre(theatreId, 42L, false)).thenReturn(TheatreManagementResponse.builder().build());
        when(sectionService.getSectionsByAuditorium(auditoriumId)).thenReturn(List.of(
                SectionResponse.builder().sectionId(1L).sectionName("Balcony").sectionStatus(SectionStatus.ACTIVE).build(),
                SectionResponse.builder().sectionId(2L).sectionName("Stalls").sectionStatus(SectionStatus.ACTIVE).build()
        ));
        when(seatService.getSeatsBySection(1L)).thenReturn(List.of(
                SeatResponse.builder().seatId(11L).seatStatus(SeatStatus.ACTIVE).build()
        ));
        ShowSectionPrice existingSec1 = ShowSectionPrice.builder().priceId(101L).showId(showId).sectionId(1L).price(new BigDecimal("300.00")).build();
        ShowSectionPrice existingSec2 = ShowSectionPrice.builder().priceId(102L).showId(showId).sectionId(2L).price(new BigDecimal("200.00")).build();
        ShowSectionPrice updatedSec1 = ShowSectionPrice.builder().priceId(101L).showId(showId).sectionId(1L).price(new BigDecimal("375.00")).build();
        when(showSectionPriceRepository.findByShowIdOrderBySectionIdAsc(showId))
                .thenReturn(List.of(existingSec1, existingSec2))
                .thenReturn(List.of(updatedSec1, existingSec2));
        when(showInventoryRepository.existsActiveHoldsForShowAndSection(eq(showId), eq(1L), any())).thenReturn(false);

        ReplaceShowPricingRequest request = ReplaceShowPricingRequest.builder()
                .sections(List.of(SectionPriceItemRequest.builder().sectionId(1L).price(new BigDecimal("375.00")).build()))
                .build();

        List<ShowSectionPriceResponse> result = showPricingService.replaceShowPricing(showId, request, 42L, false);
        assertThat(result).hasSize(2);
        assertThat(result.get(0).getPrice()).isEqualByComparingTo("375.00");
        assertThat(result.get(1).getPrice()).isEqualByComparingTo("200.00");
    }

    @Test
    @DisplayName("replaceShowPricing: rejects non-scheduled show with ConflictException")
    void replaceShowPricing_nonScheduledStatus_throwsConflict() {
        Long showId = 100L;
        ShowResponse cancelledShow = ShowResponse.builder()
                .showId(showId)
                .showStatus(ShowStatus.CANCELLED)
                .build();
        when(showService.lockShowForPricing(showId)).thenReturn(cancelledShow);

        ReplaceShowPricingRequest request = ReplaceShowPricingRequest.builder()
                .sections(List.of(SectionPriceItemRequest.builder().sectionId(1L).price(new BigDecimal("100.00")).build()))
                .build();

        assertThatThrownBy(() -> showPricingService.replaceShowPricing(showId, request, 42L, false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("CANCELLED");
    }

    @Test
    @DisplayName("replaceShowPricing: rejects unauthorized user with TheatreAccessDeniedException")
    void replaceShowPricing_unauthorized_throwsAccessDenied() {
        Long showId = 100L;
        Long scheduleId = 50L;
        Long theatreId = 5L;

        ShowResponse lockedShow = ShowResponse.builder()
                .showId(showId)
                .scheduleId(scheduleId)
                .auditoriumId(10L)
                .showStatus(ShowStatus.SCHEDULED)
                .build();
        when(showService.lockShowForPricing(showId)).thenReturn(lockedShow);

        ScheduleResponse schedule = ScheduleResponse.builder()
                .scheduleId(scheduleId)
                .theatreId(theatreId)
                .build();
        when(scheduleService.getScheduleById(scheduleId)).thenReturn(schedule);

        when(theatreService.getManagementTheatre(theatreId, 99L, false))
                .thenThrow(new TheatreAccessDeniedException("Not theatre host"));

        ReplaceShowPricingRequest request = ReplaceShowPricingRequest.builder()
                .sections(List.of(SectionPriceItemRequest.builder().sectionId(1L).price(new BigDecimal("100.00")).build()))
                .build();

        assertThatThrownBy(() -> showPricingService.replaceShowPricing(showId, request, 99L, false))
                .isInstanceOf(TheatreAccessDeniedException.class);
    }

    @Test
    @DisplayName("replaceShowPricing: rejects duplicate section IDs in request")
    void replaceShowPricing_duplicateSectionIds_throwsIllegalArgument() {
        Long showId = 100L;
        Long scheduleId = 50L;
        Long auditoriumId = 10L;

        ShowResponse lockedShow = ShowResponse.builder()
                .showId(showId)
                .scheduleId(scheduleId)
                .auditoriumId(auditoriumId)
                .showStatus(ShowStatus.SCHEDULED)
                .build();
        when(showService.lockShowForPricing(showId)).thenReturn(lockedShow);

        when(scheduleService.getScheduleById(scheduleId)).thenReturn(ScheduleResponse.builder().theatreId(5L).build());
        when(theatreService.getManagementTheatre(5L, 42L, false)).thenReturn(TheatreManagementResponse.builder().build());

        List<SectionResponse> sections = List.of(
                SectionResponse.builder().sectionId(1L).sectionName("Balcony").sectionStatus(SectionStatus.ACTIVE).build(),
                SectionResponse.builder().sectionId(2L).sectionName("Stalls").sectionStatus(SectionStatus.ACTIVE).build()
        );
        when(sectionService.getSectionsByAuditorium(auditoriumId)).thenReturn(sections);

        ReplaceShowPricingRequest request = ReplaceShowPricingRequest.builder()
                .sections(List.of(
                        SectionPriceItemRequest.builder().sectionId(1L).price(new BigDecimal("200.00")).build(),
                        SectionPriceItemRequest.builder().sectionId(1L).price(new BigDecimal("250.00")).build()
                ))
                .build();

        assertThatThrownBy(() -> showPricingService.replaceShowPricing(showId, request, 42L, false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Duplicate section ID");
    }

    @Test
    @DisplayName("replaceShowPricing: rejects unknown section IDs not in auditorium")
    void replaceShowPricing_unknownSectionId_throwsIllegalArgument() {
        Long showId = 100L;
        Long scheduleId = 50L;
        Long auditoriumId = 10L;

        ShowResponse lockedShow = ShowResponse.builder()
                .showId(showId)
                .scheduleId(scheduleId)
                .auditoriumId(auditoriumId)
                .showStatus(ShowStatus.SCHEDULED)
                .build();
        when(showService.lockShowForPricing(showId)).thenReturn(lockedShow);

        when(scheduleService.getScheduleById(scheduleId)).thenReturn(ScheduleResponse.builder().theatreId(5L).build());
        when(theatreService.getManagementTheatre(5L, 42L, false)).thenReturn(TheatreManagementResponse.builder().build());

        List<SectionResponse> sections = List.of(
                SectionResponse.builder().sectionId(1L).sectionName("Balcony").sectionStatus(SectionStatus.ACTIVE).build()
        );
        when(sectionService.getSectionsByAuditorium(auditoriumId)).thenReturn(sections);

        ReplaceShowPricingRequest request = ReplaceShowPricingRequest.builder()
                .sections(List.of(
                        SectionPriceItemRequest.builder().sectionId(999L).price(new BigDecimal("200.00")).build()
                ))
                .build();

        assertThatThrownBy(() -> showPricingService.replaceShowPricing(showId, request, 42L, false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("does not belong to auditorium");
    }

    @Test
    @DisplayName("replaceShowPricing: rejects INACTIVE section or section without ACTIVE seats with ConflictException")
    void replaceShowPricing_ineligibleSection_throwsConflict() {
        Long showId = 100L;
        Long scheduleId = 50L;
        Long auditoriumId = 10L;

        ShowResponse lockedShow = ShowResponse.builder()
                .showId(showId)
                .scheduleId(scheduleId)
                .auditoriumId(auditoriumId)
                .showStatus(ShowStatus.SCHEDULED)
                .build();
        when(showService.lockShowForPricing(showId)).thenReturn(lockedShow);
        when(scheduleService.getScheduleById(scheduleId)).thenReturn(ScheduleResponse.builder().theatreId(5L).build());
        when(theatreService.getManagementTheatre(5L, 42L, false)).thenReturn(TheatreManagementResponse.builder().build());

        List<SectionResponse> sections = List.of(
                SectionResponse.builder().sectionId(1L).sectionName("Balcony").sectionStatus(SectionStatus.INACTIVE).build(),
                SectionResponse.builder().sectionId(2L).sectionName("Stalls").sectionStatus(SectionStatus.ACTIVE).build()
        );
        when(sectionService.getSectionsByAuditorium(auditoriumId)).thenReturn(sections);

        ReplaceShowPricingRequest inactiveReq = ReplaceShowPricingRequest.builder()
                .sections(List.of(SectionPriceItemRequest.builder().sectionId(1L).price(new BigDecimal("200.00")).build()))
                .build();
        assertThatThrownBy(() -> showPricingService.replaceShowPricing(showId, inactiveReq, 42L, false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("inactive or deleted section");

        when(seatService.getSeatsBySection(2L)).thenReturn(List.of(
                SeatResponse.builder().seatId(21L).seatStatus(SeatStatus.INACTIVE).build()
        ));
        ReplaceShowPricingRequest noActiveSeatsReq = ReplaceShowPricingRequest.builder()
                .sections(List.of(SectionPriceItemRequest.builder().sectionId(2L).price(new BigDecimal("200.00")).build()))
                .build();
        assertThatThrownBy(() -> showPricingService.replaceShowPricing(showId, noActiveSeatsReq, 42L, false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("no ACTIVE physical seats");
    }

    @Test
    @DisplayName("replaceShowPricing: rejects when auditorium has no configured sections")
    void replaceShowPricing_noAuditoriumSections_throwsIllegalState() {
        Long showId = 100L;
        Long scheduleId = 50L;
        Long auditoriumId = 10L;

        ShowResponse lockedShow = ShowResponse.builder()
                .showId(showId)
                .scheduleId(scheduleId)
                .auditoriumId(auditoriumId)
                .showStatus(ShowStatus.SCHEDULED)
                .build();
        when(showService.lockShowForPricing(showId)).thenReturn(lockedShow);

        when(scheduleService.getScheduleById(scheduleId)).thenReturn(ScheduleResponse.builder().theatreId(5L).build());
        when(theatreService.getManagementTheatre(5L, 42L, false)).thenReturn(TheatreManagementResponse.builder().build());

        when(sectionService.getSectionsByAuditorium(auditoriumId)).thenReturn(Collections.emptyList());

        ReplaceShowPricingRequest request = ReplaceShowPricingRequest.builder()
                .sections(List.of(
                        SectionPriceItemRequest.builder().sectionId(1L).price(new BigDecimal("200.00")).build()
                ))
                .build();

        assertThatThrownBy(() -> showPricingService.replaceShowPricing(showId, request, 42L, false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("no configured sections");
    }

    @Test
    @DisplayName("replaceShowPricing: checks active holds using injected Clock instant")
    void replaceShowPricing_usesInjectedClockForActiveHoldCheck() {
        Long showId = 100L;
        Long scheduleId = 50L;
        Long auditoriumId = 10L;

        when(showService.lockShowForPricing(showId)).thenReturn(ShowResponse.builder()
                .showId(showId)
                .scheduleId(scheduleId)
                .auditoriumId(auditoriumId)
                .showStatus(ShowStatus.SCHEDULED)
                .build());
        when(scheduleService.getScheduleById(scheduleId)).thenReturn(ScheduleResponse.builder().theatreId(5L).build());
        when(theatreService.getManagementTheatre(5L, 42L, false)).thenReturn(TheatreManagementResponse.builder().build());
        when(sectionService.getSectionsByAuditorium(auditoriumId)).thenReturn(List.of(
                SectionResponse.builder().sectionId(1L).sectionName("Stalls").sectionStatus(SectionStatus.ACTIVE).build()
        ));
        when(seatService.getSeatsBySection(1L)).thenReturn(List.of(
                SeatResponse.builder().seatId(11L).seatStatus(SeatStatus.ACTIVE).build()
        ));
        when(showSectionPriceRepository.findByShowIdOrderBySectionIdAsc(showId)).thenReturn(List.of(
                ShowSectionPrice.builder().priceId(9L).showId(showId).sectionId(1L).price(new BigDecimal("150.00")).build()
        ));
        when(showInventoryRepository.existsActiveHoldsForShowAndSection(eq(showId), eq(1L), eq(FIXED_INSTANT)))
                .thenReturn(true);

        ReplaceShowPricingRequest request = ReplaceShowPricingRequest.builder()
                .sections(List.of(
                        SectionPriceItemRequest.builder().sectionId(1L).price(new BigDecimal("200.00")).build()
                ))
                .build();

        assertThatThrownBy(() -> showPricingService.replaceShowPricing(showId, request, 42L, false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("active seat holds");

        verify(showInventoryRepository).existsActiveHoldsForShowAndSection(eq(showId), eq(1L), eq(FIXED_INSTANT));
    }
}

