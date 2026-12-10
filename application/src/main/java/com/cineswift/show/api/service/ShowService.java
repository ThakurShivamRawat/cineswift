package com.cineswift.show.api.service;

import com.cineswift.show.api.dto.CreateShowRequest;
import com.cineswift.show.api.dto.ShowResponse;
import com.cineswift.show.api.dto.UpdateShowRequest;

import java.util.List;
import java.util.Optional;

public interface ShowService {

    ShowResponse createShow(CreateShowRequest request, Long authenticatedUserId, boolean isAdmin);

    ShowResponse getShowById(Long showId);

    ShowResponse getShowByIdForManagement(Long showId);

    Optional<ShowResponse> findHistoricalShowById(Long showId);

    List<ShowResponse> getShowsBySchedule(Long scheduleId);

    List<ShowResponse> getShowsByScheduleForManagement(Long scheduleId);

    boolean existsAnyShowForSchedule(Long scheduleId);

    boolean existsShowForScheduleAndMovieRelease(Long scheduleId, Long movieId, Long movieReleaseId);

    void cancelScheduledShowsForScheduleInTx(Long scheduleId, String cancellationReason);

    ShowResponse updateShow(Long showId, UpdateShowRequest request, Long authenticatedUserId, boolean isAdmin);

    ShowResponse updateShow(Long showId, UpdateShowRequest request, Long expectedAuditoriumId, Long authenticatedUserId, boolean isAdmin);

    ShowResponse cancelShow(Long showId, String cancellationReason, Long authenticatedUserId, boolean isAdmin);

    default ShowResponse cancelShow(Long showId, Long authenticatedUserId, boolean isAdmin) {
        return cancelShow(showId, "Show cancelled", authenticatedUserId, isAdmin);
    }

    void deleteShow(Long showId, Long authenticatedUserId, boolean isAdmin);

    ShowResponse lockShowForConfigurationUpdate(Long showId);

    ShowResponse lockShowForHoldAcquisition(Long showId);

    ShowResponse lockShowForBooking(Long showId);

    ShowResponse lockShowForCancellation(Long showId);

    ShowResponse lockShowForPricing(Long showId);

    List<Long> findShowIdsByAuditoriumIds(List<Long> auditoriumIds);
}
