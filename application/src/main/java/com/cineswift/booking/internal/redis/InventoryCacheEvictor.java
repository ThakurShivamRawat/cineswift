package com.cineswift.booking.internal.redis;

import com.cineswift.common.observability.CineSwiftMetrics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/**
 * Manages atomic invalidation of the show inventory response cache and generation rotation.
 *
 * <p>During post-commit invalidation, rotates the per-show generation token to a fresh UUID
 * and deletes the inventory cache key atomically within a Redis MULTI/EXEC block.</p>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class InventoryCacheEvictor {

    private final StringRedisTemplate stringRedisTemplate;
    private final CineSwiftMetrics cineSwiftMetrics;

    public void evict(Long showId) {
        if (showId == null || stringRedisTemplate == null) {
            return;
        }

        try {
            String cacheKey = BookingRedisKeys.inventoryCacheKey(showId);
            String genKey = BookingRedisKeys.inventoryGenerationKey(showId);
            String newGen = UUID.randomUUID().toString();

            stringRedisTemplate.execute(new SessionCallback<List<Object>>() {
                @Override
                @SuppressWarnings("unchecked")
                public List<Object> execute(RedisOperations operations) throws DataAccessException {
                    operations.multi();
                    operations.opsForValue().set(genKey, newGen);
                    operations.delete(cacheKey);
                    return operations.exec();
                }
            });
            cineSwiftMetrics.recordCacheEviction("success");
            log.debug("Rotated inventory generation token to {} and evicted cache for show {}", newGen, showId);
        } catch (Exception e) {
            cineSwiftMetrics.recordCacheEviction("redis_error");
            log.warn("Failed to atomically rotate cache generation and invalidate inventory cache for show {}: {}",
                    showId, e.getMessage());
        }
    }
}

