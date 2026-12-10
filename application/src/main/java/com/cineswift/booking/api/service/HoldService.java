package com.cineswift.booking.api.service;

import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.internal.model.HoldSession;

import java.util.List;

public interface HoldService {

    HoldResponse acquireHold(Long showId, Long authenticatedUserId, List<Long> seatIds);

    void releaseHold(Long showId, String holdId, Long authenticatedUserId);

    HoldSession getHoldSession(Long showId, String holdId, Long authenticatedUserId);

    void compensateFailedHoldAcquisition(Long showId, String holdId, Long userId, List<Long> seatIds);

    long getActiveHoldsCount(Long showId);

    void invalidateShowHolds(Long showId);
}

