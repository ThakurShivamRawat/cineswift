package com.cineswift.common.lock;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Collections;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class RedisDistributedLockService {

    private final StringRedisTemplate stringRedisTemplate;
    private final com.cineswift.common.observability.CineSwiftMetrics cineSwiftMetrics;

    private static final String RELEASE_LOCK_LUA = """
            if redis.call('get', KEYS[1]) == ARGV[1] then
                return redis.call('del', KEYS[1])
            else
                return 0
            end
            """;

    private final DefaultRedisScript<Long> releaseScript = new DefaultRedisScript<>(RELEASE_LOCK_LUA, Long.class);

    private String determineLockType(String lockKey) {
        if (lockKey == null) {
            return "unknown";
        }
        if (lockKey.contains("inventory")) {
            return "inventory";
        }
        if (lockKey.contains("auditorium")) {
            return "auditorium";
        }
        return "other";
    }

    public Optional<DistributedLockHandle> acquireLock(String lockKey, Duration ttl) {
        String token = UUID.randomUUID().toString();
        String lockType = determineLockType(lockKey);
        try {
            Boolean success = stringRedisTemplate.opsForValue().setIfAbsent(lockKey, token, ttl);
            if (Boolean.TRUE.equals(success)) {
                cineSwiftMetrics.recordLockAcquisition(lockType, "success");
                log.debug("Acquired Redis lock {} with token {}", lockKey, token);
                return Optional.of(new DistributedLockHandle(lockKey, token, true, false, () -> releaseLock(lockKey, token)));
            }
        } catch (Exception e) {
            cineSwiftMetrics.recordLockAcquisition(lockType, "redis_error_fallback");
            log.warn("Redis unavailable during acquireLock for key {}: {}. Failing open to PostgreSQL.", lockKey, e.getMessage());
            return Optional.of(new DistributedLockHandle(lockKey, null, false, true, () -> {}));
        }
        return Optional.empty();
    }

    public DistributedLockHandle tryAcquireLock(String lockKey, Duration ttl, Duration maxWait) {
        long start = System.currentTimeMillis();
        long deadline = start + maxWait.toMillis();
        String lockType = determineLockType(lockKey);

        while (System.currentTimeMillis() <= deadline) {
            Optional<DistributedLockHandle> handle = acquireLock(lockKey, ttl);
            if (handle.isPresent()) {
                cineSwiftMetrics.recordLockWaitDuration(lockType, Duration.ofMillis(System.currentTimeMillis() - start));
                return handle.get();
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }

        cineSwiftMetrics.recordLockWaitDuration(lockType, Duration.ofMillis(System.currentTimeMillis() - start));
        cineSwiftMetrics.recordLockAcquisition(lockType, "timeout_contention");
        log.warn("Failed to acquire Redis lock {} within wait limit {}", lockKey, maxWait);
        // Fail-open to allow PostgreSQL transactions to guarantee invariants
        return new DistributedLockHandle(lockKey, null, false, true, () -> {});
    }

    public boolean releaseLock(String lockKey, String token) {
        if (lockKey == null || token == null) {
            return false;
        }
        String lockType = determineLockType(lockKey);
        try {
            Long result = stringRedisTemplate.execute(releaseScript, Collections.singletonList(lockKey), token);
            boolean released = result != null && result > 0;
            if (released) {
                cineSwiftMetrics.recordLockRelease(lockType, "success");
                log.debug("Released Redis lock {} with token {}", lockKey, token);
            } else {
                cineSwiftMetrics.recordLockRelease(lockType, "failed_expired");
                log.warn("Failed to release Redis lock {} with token {} (expired or ownership changed)", lockKey, token);
            }
            return released;
        } catch (Exception e) {
            cineSwiftMetrics.recordLockRelease(lockType, "redis_error");
            log.warn("Redis unavailable during releaseLock for key {}: {}", lockKey, e.getMessage());
            return false;
        }
    }
}

