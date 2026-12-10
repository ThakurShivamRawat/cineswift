package com.cineswift.common.lock;

public record DistributedLockHandle(
        String key,
        String token,
        boolean acquired,
        boolean fallback,
        Runnable releaseAction
) implements AutoCloseable {

    public DistributedLockHandle(String key, String token, boolean acquired, Runnable releaseAction) {
        this(key, token, acquired, false, releaseAction);
    }

    @Override
    public void close() {
        if (acquired && releaseAction != null) {
            releaseAction.run();
        }
    }
}
