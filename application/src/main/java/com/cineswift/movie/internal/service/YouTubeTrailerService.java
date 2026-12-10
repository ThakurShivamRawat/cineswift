package com.cineswift.movie.internal.service;

import java.util.Collection;
import java.util.Set;

public interface YouTubeTrailerService {

    /**
     * Validates availability of the given video IDs during Movie creation or trailer update.
     * Throws IllegalArgumentException if any video ID is confirmed unavailable or private.
     * Throws YouTubeServiceUnavailableException if the YouTube API key is missing or external call fails.
     */
    void validateTrailersAvailable(Collection<String> videoIds);

    /**
     * Queries YouTube for video availability in batches (for periodic background pruning).
     * Returns the set of video IDs that are confirmed unavailable, deleted, or private.
     * In case of missing API key, network error, or quota error, returns an empty set without throwing.
     */
    Set<String> findConfirmedUnavailableVideoIds(Collection<String> videoIds);
}

