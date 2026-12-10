package com.cineswift.booking.internal.service;

import com.cineswift.booking.api.dto.inventory.SeatInventoryResponse;
import com.cineswift.booking.api.dto.inventory.SectionInventoryResponse;
import com.cineswift.booking.api.dto.inventory.ShowInventoryResponse;
import com.cineswift.booking.api.model.BookingSeatStatus;
import com.cineswift.booking.api.model.SeatAvailabilityStatus;
import com.cineswift.booking.api.model.ShowInventoryStatus;
import com.cineswift.booking.api.service.ShowInventoryService;
import com.cineswift.booking.internal.entity.BookingSeat;
import com.cineswift.booking.internal.entity.ShowInventory;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
import com.cineswift.booking.internal.redis.BookingRedisKeys;
import com.cineswift.booking.internal.repository.BookingSeatRepository;
import com.cineswift.booking.internal.repository.ShowInventoryRepository;
import com.cineswift.booking.internal.repository.ShowSectionPriceRepository;
import com.cineswift.common.lock.DistributedLockHandle;
import com.cineswift.common.lock.RedisDistributedLockService;
import com.cineswift.show.api.dto.ShowResponse;
import com.cineswift.show.api.service.ShowService;
import com.cineswift.theatre.api.dto.SeatResponse;
import com.cineswift.theatre.api.dto.SectionResponse;
import com.cineswift.theatre.api.model.SeatStatus;
import com.cineswift.theatre.api.model.SectionStatus;
import com.cineswift.theatre.api.service.SeatService;
import com.cineswift.theatre.api.service.SectionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ShowInventoryServiceImpl implements ShowInventoryService {

    private final ShowService showService;
    private final SectionService sectionService;
    private final SeatService seatService;
    private final ShowInventoryRepository showInventoryRepository;
    private final BookingSeatRepository bookingSeatRepository;
    private final ShowSectionPriceRepository showSectionPriceRepository;
    private final StringRedisTemplate stringRedisTemplate;
    private final RedisDistributedLockService redisDistributedLockService;
    private final ObjectMapper objectMapper;
    private final com.cineswift.common.observability.CineSwiftMetrics cineSwiftMetrics;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public ShowInventoryResponse getShowInventory(Long showId) {
        if (showId == null) {
            throw new IllegalArgumentException("Show ID must not be null");
        }

        ShowResponse show = showService.getShowById(showId);

        String cacheKey = BookingRedisKeys.inventoryCacheKey(showId);
        String genKey = BookingRedisKeys.inventoryGenerationKey(showId);
        String lockKey = "cineswift:lock:inventory:" + showId;

        // 1. Best-effort cache-aside read from Redis (fast-path)
        try {
            String cached = stringRedisTemplate.opsForValue().get(cacheKey);
            if (cached != null) {
                cineSwiftMetrics.recordCacheRequest("hit");
                return objectMapper.readValue(cached, ShowInventoryResponse.class);
            }
            cineSwiftMetrics.recordCacheRequest("miss");
        } catch (Exception e) {
            cineSwiftMetrics.recordCacheRequest("redis_error");
            log.warn("Redis inventory cache read failed for show {}: {}", showId, e.getMessage());
        }

        // 2. Cache stampede protection via double-checked distributed locking
        try (DistributedLockHandle lock = redisDistributedLockService.tryAcquireLock(lockKey, Duration.ofSeconds(5), Duration.ofSeconds(2))) {
            // Recheck cache under lock
            try {
                String cached = stringRedisTemplate.opsForValue().get(cacheKey);
                if (cached != null) {
                    cineSwiftMetrics.recordCacheRequest("hit");
                    return objectMapper.readValue(cached, ShowInventoryResponse.class);
                }
            } catch (Exception e) {
                cineSwiftMetrics.recordCacheRequest("redis_error");
                log.warn("Redis inventory cache recheck failed for show {}: {}", showId, e.getMessage());
            }

            // 3. Capture generation token BEFORE loading PostgreSQL inventory snapshot
            String capturedGen = null;
            try {
                capturedGen = stringRedisTemplate.opsForValue().get(genKey);
                if (capturedGen == null) {
                    String initialGen = UUID.randomUUID().toString();
                    Boolean set = stringRedisTemplate.opsForValue().setIfAbsent(genKey, initialGen);
                    capturedGen = Boolean.TRUE.equals(set) ? initialGen : stringRedisTemplate.opsForValue().get(genKey);
                }
            } catch (Exception e) {
                log.warn("Redis generation token capture failed for show {}: {}", showId, e.getMessage());
            }

        // 3. Authoritative assembly from PostgreSQL
        List<SectionResponse> sections = sectionService.getSectionsByAuditorium(show.getAuditoriumId());

        List<ShowSectionPrice> pricingList = showSectionPriceRepository.findByShowIdOrderBySectionIdAsc(showId);
        Map<Long, BigDecimal> sectionPrices = pricingList.stream()
                .collect(Collectors.toMap(ShowSectionPrice::getSectionId, ShowSectionPrice::getPrice));

        List<ShowInventory> inventoryList = showInventoryRepository.findByShowIdOrderBySeatIdAsc(showId);
        Map<Long, ShowInventory> inventoryMap = inventoryList.stream()
                .collect(Collectors.toMap(ShowInventory::getSeatId, Function.identity()));

        List<BookingSeat> bookedSeats = bookingSeatRepository.findByShowIdAndSeatStatus(showId, BookingSeatStatus.BOOKED);
        Set<Long> bookedSeatIds = bookedSeats.stream()
                .map(BookingSeat::getSeatId)
                .collect(Collectors.toSet());

        Instant now = Instant.now(effectiveClock());
        List<SectionInventoryResponse> sectionResponses = new ArrayList<>(sections.size());

        for (SectionResponse section : sections) {
            if (section.getSectionStatus() == SectionStatus.DELETED) {
                continue;
            }
            List<SeatResponse> seats = seatService.getSeatsBySection(section.getSectionId());
            seats.sort(Comparator.comparing(SeatResponse::getRowName)
                    .thenComparing(SeatResponse::getSeatPosition));

            List<SeatInventoryResponse> seatResponses = new ArrayList<>(seats.size());
            for (SeatResponse seat : seats) {
                if (seat.getSeatStatus() == SeatStatus.DELETED) {
                    continue;
                }
                ShowInventory inv = inventoryMap.get(seat.getSeatId());
                if (inv == null) {
                    throw new com.cineswift.booking.api.exception.ShowInventoryIntegrityException(
                            String.format("Show inventory integrity error: physical seat %d in show %d has no inventory record", seat.getSeatId(), showId));
                }

                SeatAvailabilityStatus status;
                if (bookedSeatIds.contains(seat.getSeatId()) || inv.getStatus() == ShowInventoryStatus.BOOKED) {
                    status = SeatAvailabilityStatus.BOOKED;
                } else if (inv.getStatus() == ShowInventoryStatus.INACTIVE
                        || section.getSectionStatus() != SectionStatus.ACTIVE
                        || seat.getSeatStatus() != SeatStatus.ACTIVE) {
                    status = SeatAvailabilityStatus.INACTIVE;
                } else if (inv.getStatus() == ShowInventoryStatus.HELD) {
                    if (inv.getHoldExpiresAt() != null && inv.getHoldExpiresAt().isAfter(now)) {
                        status = SeatAvailabilityStatus.HELD;
                    } else {
                        status = SeatAvailabilityStatus.AVAILABLE;
                    }
                } else {
                    status = SeatAvailabilityStatus.AVAILABLE;
                }

                seatResponses.add(SeatInventoryResponse.builder()
                        .seatId(seat.getSeatId())
                        .rowName(seat.getRowName())
                        .seatPosition(seat.getSeatPosition())
                        .gridRow(seat.getGridRow())
                        .gridCol(seat.getGridCol())
                        .status(status)
                        .build());
            }

            if (!seatResponses.isEmpty()) {
                sectionResponses.add(SectionInventoryResponse.builder()
                        .sectionId(section.getSectionId())
                        .sectionName(section.getSectionName())
                        .price(sectionPrices.get(section.getSectionId()))
                        .seats(seatResponses)
                        .build());
            }
        }

        ShowInventoryResponse response = ShowInventoryResponse.builder()
                .showId(showId)
                .auditoriumId(show.getAuditoriumId())
                .sections(sectionResponses)
                .build();

        // 4. Safe TTL calculation immediately before attempting cache write
        Instant writeAttemptTime = Instant.now(effectiveClock());
        java.util.Optional<Instant> earliestHoldExpiry = inventoryList.stream()
                .filter(inv -> inv.getStatus() == ShowInventoryStatus.HELD && inv.getHoldExpiresAt() != null && inv.getHoldExpiresAt().isAfter(writeAttemptTime))
                .map(ShowInventory::getHoldExpiresAt)
                .min(Comparator.naturalOrder());

        Duration effectiveTtl;
        if (earliestHoldExpiry.isEmpty()) {
            effectiveTtl = Duration.ofSeconds(10);
        } else {
            Instant earliest = earliestHoldExpiry.get();
            Duration remaining = Duration.between(writeAttemptTime, earliest);
            Duration latencyBuffer = Duration.ofMillis(250);
            Duration safeRemaining = remaining.minus(latencyBuffer);
            if (safeRemaining.toMillis() < 1000) {
                cineSwiftMetrics.recordCachePopulation("skipped_ttl_close");
                log.debug("Earliest hold expiration is too close for show {} (safe remaining {} ms < 1000 ms); skipping cache population",
                        showId, safeRemaining.toMillis());
                return response;
            }
            effectiveTtl = safeRemaining.compareTo(Duration.ofSeconds(10)) < 0 ? safeRemaining : Duration.ofSeconds(10);
        }

        // 5. Conditional atomic compare-and-write with WATCH/MULTI/EXEC
        if (capturedGen != null) {
            final String expectedGen = capturedGen;
            final Duration ttl = effectiveTtl;
            try {
                String jsonResponse = objectMapper.writeValueAsString(response);
                List<Object> results = stringRedisTemplate.execute(new SessionCallback<List<Object>>() {
                    @Override
                    @SuppressWarnings("unchecked")
                    public List<Object> execute(RedisOperations operations) throws DataAccessException {
                        operations.watch(genKey);
                        String currentGen = (String) operations.opsForValue().get(genKey);
                        if (currentGen == null || !currentGen.equals(expectedGen)) {
                            operations.unwatch();
                            return null;
                        }
                        operations.multi();
                        operations.opsForValue().set(cacheKey, jsonResponse, ttl);
                        return operations.exec();
                    }
                });
                if (results == null || results.isEmpty()) {
                    cineSwiftMetrics.recordCachePopulation("skipped_token_mismatch");
                    log.debug("Cache population abandoned for show {}: generation changed or transaction aborted", showId);
                } else {
                    cineSwiftMetrics.recordCachePopulation("success");
                }
            } catch (Exception e) {
                cineSwiftMetrics.recordCachePopulation("redis_error");
                log.warn("Redis inventory cache conditional write failed for show {}: {}", showId, e.getMessage());
            }
        }

            return response;
        }
    }

    private Clock effectiveClock() {
        return clock != null ? clock : Clock.system(ZoneId.of("Asia/Kolkata"));
    }
}
