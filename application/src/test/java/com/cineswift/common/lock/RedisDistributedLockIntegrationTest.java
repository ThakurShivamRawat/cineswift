package com.cineswift.common.lock;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class RedisDistributedLockIntegrationTest {

    @Autowired
    private RedisDistributedLockService lockService;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Test
    @DisplayName("Lock acquisition, mutual exclusion, and Lua compare-and-delete release")
    void lockAcquisitionAndRelease() {
        String key = "test:lock:" + UUID.randomUUID();

        // 1. Process 1 acquires lock
        Optional<DistributedLockHandle> handle1Opt = lockService.acquireLock(key, Duration.ofSeconds(5));
        assertThat(handle1Opt).isPresent();
        DistributedLockHandle handle1 = handle1Opt.get();
        assertThat(handle1.acquired()).isTrue();

        // 2. Process 2 attempts to acquire same key while held -> fails
        Optional<DistributedLockHandle> handle2Opt = lockService.acquireLock(key, Duration.ofSeconds(5));
        assertThat(handle2Opt).isEmpty();

        // 3. Process 1 releases lock
        boolean released = lockService.releaseLock(key, handle1.token());
        assertThat(released).isTrue();

        // 4. Now key is free, Process 2 can acquire
        Optional<DistributedLockHandle> handle3Opt = lockService.acquireLock(key, Duration.ofSeconds(5));
        assertThat(handle3Opt).isPresent();
        lockService.releaseLock(key, handle3Opt.get().token());
    }

    @Test
    @DisplayName("Ownership safety: Different token cannot release another process's lock via Lua script")
    void differentTokenCannotReleaseLock() {
        String key = "test:lock:ownership:" + UUID.randomUUID();

        Optional<DistributedLockHandle> handleOpt = lockService.acquireLock(key, Duration.ofSeconds(5));
        assertThat(handleOpt).isPresent();
        DistributedLockHandle handle = handleOpt.get();

        // Rogue process attempts release with fake token
        boolean rogueRelease = lockService.releaseLock(key, "fake-rogue-token");
        assertThat(rogueRelease).isFalse();

        // Verify key is still held in Redis
        assertThat(stringRedisTemplate.hasKey(key)).isTrue();

        // Legitimate release succeeds
        boolean legitRelease = lockService.releaseLock(key, handle.token());
        assertThat(legitRelease).isTrue();
        assertThat(stringRedisTemplate.hasKey(key)).isFalse();
    }

    @Test
    @DisplayName("AutoCloseable try-with-resources automatically releases lock")
    void tryWithResourcesReleasesLock() {
        String key = "test:lock:autoclose:" + UUID.randomUUID();

        try (DistributedLockHandle lock = lockService.tryAcquireLock(key, Duration.ofSeconds(5), Duration.ofMillis(500))) {
            assertThat(lock.acquired()).isTrue();
            assertThat(stringRedisTemplate.hasKey(key)).isTrue();
        }

        // After leaving scope, lock is immediately released
        assertThat(stringRedisTemplate.hasKey(key)).isFalse();
    }
}

