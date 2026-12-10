package com.cineswift.schedule.api.model;

/**
 * Operational mode when deactivating an active or suspended schedule.
 */
public enum ScheduleDeactivationMode {
    /**
     * Suspends new customer browsing, holds, and bookings while preserving existing shows, holds, and bookings.
     */
    MAINTENANCE,

    /**
     * Atomically cancels all remaining SCHEDULED shows in the schedule and transitions the schedule to INACTIVE.
     */
    CANCEL_ALL_SHOWS
}
