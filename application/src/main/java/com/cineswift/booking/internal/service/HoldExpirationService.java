package com.cineswift.booking.internal.service;

import com.cineswift.booking.internal.repository.ShowInventoryRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
@Slf4j
public class HoldExpirationService {

    private final ShowInventoryRepository showInventoryRepository;
    private final HoldExpirationWorker holdExpirationWorker;
    private final Clock clock;

    public HoldExpirationService(
            ShowInventoryRepository showInventoryRepository,
            HoldExpirationWorker holdExpirationWorker) {
        this(showInventoryRepository, holdExpirationWorker, Clock.system(ZoneId.of("Asia/Kolkata")));
    }

    @Autowired
    public HoldExpirationService(
            ShowInventoryRepository showInventoryRepository,
            HoldExpirationWorker holdExpirationWorker,
            Clock clock) {
        this.showInventoryRepository = showInventoryRepository;
        this.holdExpirationWorker = holdExpirationWorker;
        this.clock = clock;
    }

    private Clock effectiveClock() {
        return clock != null ? clock : Clock.system(ZoneId.of("Asia/Kolkata"));
    }

    /**
     * Non-transactional batch coordinator for recurring safety scans.
     */
    public int reclaimExpiredHoldsBatch(int batchSize) {
        Instant now = Instant.now(effectiveClock());
        List<String> expiredHoldIds = showInventoryRepository.findDistinctExpiredHoldIds(
                now, PageRequest.of(0, Math.max(1, batchSize)));

        if (expiredHoldIds.isEmpty()) {
            return 0;
        }

        int reclaimed = 0;
        int skipped = 0;
        int failed = 0;

        for (String holdId : expiredHoldIds) {
            try {
                HoldExpirationResult result = holdExpirationWorker.reclaimSingleHoldGroup(holdId);
                switch (result) {
                    case RECLAIMED -> reclaimed++;
                    case SKIPPED -> skipped++;
                    case FAILED -> failed++;
                }
            } catch (Exception e) {
                failed++;
                log.error("Unexpected error in hold expiration worker for hold {}", holdId, e);
            }
        }

        log.info("HoldExpirationService batch: candidates={} reclaimed={} skipped={} failed={}",
                expiredHoldIds.size(), reclaimed, skipped, failed);
        return reclaimed;
    }

    /**
     * Drains all offline-expired holds upon startup using deterministic candidate tracking.
     * Prevents inconsistent or skipped groups from blocking subsequent batches or creating infinite loops.
     */
    public int drainAllExpiredHoldsStartup(int batchSize, int maxIterations) {
        Instant now = Instant.now(effectiveClock());
        Set<String> processedHoldIds = new HashSet<>();
        int totalReclaimed = 0;
        int iteration = 0;

        while (iteration < maxIterations) {
            iteration++;
            List<String> candidates;
            if (processedHoldIds.isEmpty()) {
                candidates = showInventoryRepository.findDistinctExpiredHoldIds(
                        now, PageRequest.of(0, Math.max(1, batchSize)));
            } else {
                candidates = showInventoryRepository.findDistinctExpiredHoldIdsExcluding(
                        now, processedHoldIds, PageRequest.of(0, Math.max(1, batchSize)));
            }

            if (candidates.isEmpty()) {
                break;
            }

            for (String holdId : candidates) {
                processedHoldIds.add(holdId);
                try {
                    HoldExpirationResult result = holdExpirationWorker.reclaimSingleHoldGroup(holdId);
                    if (result == HoldExpirationResult.RECLAIMED) {
                        totalReclaimed++;
                    }
                } catch (Exception e) {
                    log.error("Error during startup hold expiration drain for hold {}", holdId, e);
                }
            }
        }

        log.info("HoldExpirationService startup drain complete: iterations={} processedCandidates={} totalReclaimed={}",
                iteration, processedHoldIds.size(), totalReclaimed);
        return totalReclaimed;
    }
}
