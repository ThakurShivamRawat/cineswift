package com.cineswift.booking;

import com.cineswift.booking.api.exception.ShowPricingMissingException;
import com.cineswift.booking.internal.entity.ShowInventory;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
import com.cineswift.booking.internal.model.HoldSession;
import com.cineswift.booking.internal.redis.InventoryCacheEvictor;
import com.cineswift.booking.internal.repository.ShowInventoryRepository;
import com.cineswift.booking.internal.repository.ShowSectionPriceRepository;
import com.cineswift.booking.internal.service.HoldAcquisitionAttemptService;
import com.cineswift.booking.internal.service.HoldServiceImpl;
import com.cineswift.show.api.service.ShowService;
import com.cineswift.theatre.api.dto.SeatResponse;
import com.cineswift.theatre.api.service.SeatService;
import com.cineswift.theatre.api.service.SectionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HoldServiceImplTest {

    @Mock
    private ShowInventoryRepository showInventoryRepository;

    @Mock
    private ShowService showService;

    @Mock
    private SeatService seatService;

    @Mock
    private SectionService sectionService;

    @Mock
    private ShowSectionPriceRepository showSectionPriceRepository;

    @Mock
    private InventoryCacheEvictor inventoryCacheEvictor;

    @Mock
    private HoldAcquisitionAttemptService holdAcquisitionAttemptService;

    private HoldServiceImpl holdService;

    private final Long showId = 100L;
    private final String holdId = "hold-uuid-1234";
    private final Long userId = 42L;
    private final Instant futureExpiry = Instant.now().plusSeconds(600);

    @BeforeEach
    void setUp() {
        holdService = new HoldServiceImpl(
                showInventoryRepository,
                showService,
                seatService,
                sectionService,
                showSectionPriceRepository,
                inventoryCacheEvictor,
                holdAcquisitionAttemptService
        );
    }

    private ShowInventory createHeldInventory(Long seatId) {
        ShowInventory inv = new ShowInventory();
        inv.setShowId(showId);
        inv.setSeatId(seatId);
        inv.setHoldId(holdId);
        inv.setHeldByUserId(userId);
        inv.setHoldExpiresAt(futureExpiry);
        return inv;
    }

    @Test
    @DisplayName("1. getHoldSession succeeds when valid pricing is present for the section")
    void getHoldSession_validSectionPrice_returnsCorrectQuote() {
        Long seatId = 1L;
        Long sectionId = 10L;

        when(showInventoryRepository.findByShowIdAndHoldId(showId, holdId))
                .thenReturn(List.of(createHeldInventory(seatId)));

        when(showSectionPriceRepository.findByShowIdOrderBySectionIdAsc(showId))
                .thenReturn(List.of(
                        ShowSectionPrice.builder().sectionId(sectionId).price(new BigDecimal("250.00")).build()
                ));

        when(seatService.getSeat(seatId)).thenReturn(SeatResponse.builder()
                .seatId(seatId)
                .sectionId(sectionId)
                .rowName("A")
                .seatPosition(1)
                .build());

        HoldSession session = holdService.getHoldSession(showId, holdId, userId);

        assertThat(session).isNotNull();
        assertThat(session.getQuotes()).hasSize(1);
        assertThat(session.getQuotes().getFirst().getPrice()).isEqualTo("250.00");
        assertThat(session.getTotalAmount()).isEqualTo("250.00");
        assertThat(session.getStatus()).isEqualTo("HELD");
    }

    @Test
    @DisplayName("2. getHoldSession throws ShowPricingMissingException when pricing is missing for a required section")
    void getHoldSession_missingPricingForRequiredSection_throwsShowPricingMissingException() {
        Long seatId = 1L;
        Long sectionId = 10L;

        when(showInventoryRepository.findByShowIdAndHoldId(showId, holdId))
                .thenReturn(List.of(createHeldInventory(seatId)));

        // No pricing configured for show
        when(showSectionPriceRepository.findByShowIdOrderBySectionIdAsc(showId))
                .thenReturn(List.of());

        when(seatService.getSeat(seatId)).thenReturn(SeatResponse.builder()
                .seatId(seatId)
                .sectionId(sectionId)
                .rowName("A")
                .seatPosition(1)
                .build());

        assertThatThrownBy(() -> holdService.getHoldSession(showId, holdId, userId))
                .isInstanceOf(ShowPricingMissingException.class)
                .hasMessage("Pricing not configured for section 10 in show 100");
    }

    @Test
    @DisplayName("3. getHoldSession with seats across multiple sections calculates correct total when all priced")
    void getHoldSession_multiSectionSeats_allPriced_calculatesCorrectTotal() {
        Long seat1 = 1L;
        Long seat2 = 2L;
        Long sectionStd = 10L;
        Long sectionVip = 20L;

        when(showInventoryRepository.findByShowIdAndHoldId(showId, holdId))
                .thenReturn(List.of(createHeldInventory(seat1), createHeldInventory(seat2)));

        when(showSectionPriceRepository.findByShowIdOrderBySectionIdAsc(showId))
                .thenReturn(List.of(
                        ShowSectionPrice.builder().sectionId(sectionStd).price(new BigDecimal("150.00")).build(),
                        ShowSectionPrice.builder().sectionId(sectionVip).price(new BigDecimal("350.00")).build()
                ));

        when(seatService.getSeat(seat1)).thenReturn(SeatResponse.builder()
                .seatId(seat1)
                .sectionId(sectionStd)
                .rowName("A")
                .seatPosition(1)
                .build());

        when(seatService.getSeat(seat2)).thenReturn(SeatResponse.builder()
                .seatId(seat2)
                .sectionId(sectionVip)
                .rowName("B")
                .seatPosition(1)
                .build());

        HoldSession session = holdService.getHoldSession(showId, holdId, userId);

        assertThat(session).isNotNull();
        assertThat(session.getQuotes()).hasSize(2);
        assertThat(session.getQuotes().get(0).getPrice()).isEqualTo("150.00");
        assertThat(session.getQuotes().get(1).getPrice()).isEqualTo("350.00");
        assertThat(session.getTotalAmount()).isEqualTo("500.00");
    }

    @Test
    @DisplayName("4. getHoldSession with seats across multiple sections fails fast if any section lacks pricing")
    void getHoldSession_multiSectionSeats_oneSectionMissingPricing_throwsShowPricingMissingException() {
        Long seat1 = 1L;
        Long seat2 = 2L;
        Long sectionStd = 10L;
        Long sectionVip = 20L;

        when(showInventoryRepository.findByShowIdAndHoldId(showId, holdId))
                .thenReturn(List.of(createHeldInventory(seat1), createHeldInventory(seat2)));

        // Only sectionStd is priced; sectionVip is missing
        when(showSectionPriceRepository.findByShowIdOrderBySectionIdAsc(showId))
                .thenReturn(List.of(
                        ShowSectionPrice.builder().sectionId(sectionStd).price(new BigDecimal("150.00")).build()
                ));

        when(seatService.getSeat(seat1)).thenReturn(SeatResponse.builder()
                .seatId(seat1)
                .sectionId(sectionStd)
                .rowName("A")
                .seatPosition(1)
                .build());

        when(seatService.getSeat(seat2)).thenReturn(SeatResponse.builder()
                .seatId(seat2)
                .sectionId(sectionVip)
                .rowName("B")
                .seatPosition(1)
                .build());

        assertThatThrownBy(() -> holdService.getHoldSession(showId, holdId, userId))
                .isInstanceOf(ShowPricingMissingException.class)
                .hasMessage("Pricing not configured for section 20 in show 100");
    }

    @Test
    @DisplayName("5. Confirmation that missing pricing cannot silently become a zero-valued quote")
    void getHoldSession_missingPricingDoesNotFallBackToZero() {
        Long seatId = 5L;
        Long sectionId = 99L;

        when(showInventoryRepository.findByShowIdAndHoldId(showId, holdId))
                .thenReturn(List.of(createHeldInventory(seatId)));

        when(showSectionPriceRepository.findByShowIdOrderBySectionIdAsc(showId))
                .thenReturn(List.of());

        when(seatService.getSeat(seatId)).thenReturn(SeatResponse.builder()
                .seatId(seatId)
                .sectionId(sectionId)
                .rowName("C")
                .seatPosition(5)
                .build());

        // Verifies that ShowPricingMissingException is thrown rather than returning HoldSession with price "0.00"
        assertThatThrownBy(() -> holdService.getHoldSession(showId, holdId, userId))
                .isInstanceOf(ShowPricingMissingException.class)
                .hasMessageContaining("Pricing not configured for section 99 in show 100");
    }

    @Test
    @DisplayName("6. getHoldSession and getActiveHoldCountForShow honor injected Clock independently of system wall clock")
    void holdExpiryAndActiveCount_honorInjectedClock() {
        Instant fixedNow = Instant.parse("2026-10-10T04:30:00Z");
        java.time.Clock fixedClock = java.time.Clock.fixed(fixedNow, java.time.ZoneId.of("Asia/Kolkata"));
        HoldServiceImpl clockedService = new HoldServiceImpl(
                showInventoryRepository,
                showService,
                seatService,
                sectionService,
                showSectionPriceRepository,
                inventoryCacheEvictor,
                holdAcquisitionAttemptService,
                fixedClock,
                null
        );

        Long seatId = 1L;
        Long sectionId = 10L;

        // Valid relative to fixedClock (2026-10-10T04:35:00Z > 2026-10-10T04:30:00Z), even though in the past vs real 2026-11-12 wall clock
        ShowInventory validHoldRow = createHeldInventory(seatId);
        validHoldRow.setHoldExpiresAt(fixedNow.plusSeconds(300));
        when(showInventoryRepository.findByShowIdAndHoldId(showId, holdId)).thenReturn(List.of(validHoldRow));
        when(showSectionPriceRepository.findByShowIdOrderBySectionIdAsc(showId)).thenReturn(List.of(
                ShowSectionPrice.builder().sectionId(sectionId).price(new BigDecimal("250.00")).build()
        ));
        when(seatService.getSeat(seatId)).thenReturn(SeatResponse.builder()
                .seatId(seatId).sectionId(sectionId).rowName("A").seatPosition(1).build());

        HoldSession session = clockedService.getHoldSession(showId, holdId, userId);
        assertThat(session.getHoldId()).isEqualTo(holdId);

        // Exactly at fixedNow => expired
        ShowInventory expiredAtBoundaryRow = createHeldInventory(seatId);
        expiredAtBoundaryRow.setHoldExpiresAt(fixedNow);
        when(showInventoryRepository.findByShowIdAndHoldId(showId, holdId)).thenReturn(List.of(expiredAtBoundaryRow));

        assertThatThrownBy(() -> clockedService.getHoldSession(showId, holdId, userId))
                .isInstanceOf(com.cineswift.booking.api.exception.HoldNotFoundException.class);

        when(showInventoryRepository.countActiveHoldsForShow(showId, fixedNow)).thenReturn(3L);
        assertThat(clockedService.getActiveHoldsCount(showId)).isEqualTo(3L);
        org.mockito.Mockito.verify(showInventoryRepository).countActiveHoldsForShow(showId, fixedNow);
    }
}
