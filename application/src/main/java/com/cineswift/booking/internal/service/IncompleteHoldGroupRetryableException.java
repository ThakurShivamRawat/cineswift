package com.cineswift.booking.internal.service;

/**
 * Thrown internally during a transactional hold acquisition attempt when post-lock revalidation
 * detects that an expired hold group touching a requested seat was not completely locked.
 *
 * <p>Triggers a complete rollback of the current transactional attempt so that the
 * non-transactional coordinator can retry the operation in a clean, fresh transaction.</p>
 */
public class IncompleteHoldGroupRetryableException extends RuntimeException {

    public IncompleteHoldGroupRetryableException(String message) {
        super(message);
    }
}

