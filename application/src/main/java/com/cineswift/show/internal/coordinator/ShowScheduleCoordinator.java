package com.cineswift.show.internal.coordinator;

import com.cineswift.common.lock.DistributedLockHandle;
import com.cineswift.common.lock.RedisDistributedLockService;
import com.cineswift.show.api.dto.CreateShowRequest;
import com.cineswift.show.api.dto.ShowResponse;
import com.cineswift.show.api.dto.UpdateShowRequest;
import com.cineswift.show.api.service.ShowService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;

@Component
@RequiredArgsConstructor
@Slf4j
public class ShowScheduleCoordinator {

    private final RedisDistributedLockService lockService;
    private final ShowService showService;

    private static final Duration LOCK_TTL = Duration.ofSeconds(5);
    private static final Duration LOCK_WAIT = Duration.ofSeconds(3);

    public ShowResponse createShow(CreateShowRequest request, Long authenticatedUserId, boolean isAdmin) {
        String lockKey = "cineswift:lock:auditorium:" + request.getAuditoriumId();
        try (DistributedLockHandle lock = lockService.tryAcquireLock(lockKey, LOCK_TTL, LOCK_WAIT)) {
            return showService.createShow(request, authenticatedUserId, isAdmin);
        }
    }

    public ShowResponse updateShow(Long showId, UpdateShowRequest request, Long authenticatedUserId, boolean isAdmin) {
        ShowResponse existing = showService.getShowByIdForManagement(showId);
        Long existingAudId = existing.getAuditoriumId();
        Long targetAudId = request.getAuditoriumId();
        List<Long> audIds = Stream.of(existingAudId, targetAudId).distinct().sorted().toList();
        return executeWithAuditoriumLocks(audIds, 0, () -> showService.updateShow(showId, request, existingAudId, authenticatedUserId, isAdmin));
    }

    private ShowResponse executeWithAuditoriumLocks(List<Long> audIds, int index, Supplier<ShowResponse> action) {
        if (index >= audIds.size()) {
            return action.get();
        }
        String lockKey = "cineswift:lock:auditorium:" + audIds.get(index);
        try (DistributedLockHandle lock = lockService.tryAcquireLock(lockKey, LOCK_TTL, LOCK_WAIT)) {
            return executeWithAuditoriumLocks(audIds, index + 1, action);
        }
    }
}

