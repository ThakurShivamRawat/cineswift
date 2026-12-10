package com.cineswift.show.internal.service;

import com.cineswift.movie.api.dto.MovieReleaseResponse;
import com.cineswift.movie.api.service.MovieReleaseService;
import com.cineswift.show.api.model.ShowStatus;
import com.cineswift.show.internal.model.Show;
import com.cineswift.show.internal.repository.ShowRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
@Slf4j
public class ShowCompletionProcessor {

    private final ShowRepository showRepository;
    private final MovieReleaseService movieReleaseService;

    public enum ShowCompletionResult {
        COMPLETED,
        SKIPPED
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public ShowCompletionResult completeSingleShow(Long showId, LocalDateTime currentDateTime) {
        if (showId == null) {
            return ShowCompletionResult.SKIPPED;
        }

        Show show = showRepository.findAndLockByIdForUpdate(showId).orElse(null);
        if (show == null || show.getShowStatus() != ShowStatus.SCHEDULED) {
            return ShowCompletionResult.SKIPPED;
        }

        // Authoritative duration retrieval via admin-scoped call (never hidden if release was deactivated)
        MovieReleaseResponse release = movieReleaseService.getMovieRelease(show.getMovieId(), show.getMovieReleaseId(), true);
        int durationMinutes = release != null && release.getMovieDuration() != null ? release.getMovieDuration() : 0;
        if (durationMinutes <= 0) {
            log.warn("Show {} has non-positive movie duration {}, skipping completion", showId, durationMinutes);
            return ShowCompletionResult.SKIPPED;
        }

        LocalDateTime showStartDateTime = LocalDateTime.of(show.getShowDate(), show.getShowStartTime());
        LocalDateTime showEndDateTime = showStartDateTime.plusMinutes(durationMinutes);

        if (!currentDateTime.isBefore(showEndDateTime)) {
            show.setShowStatus(ShowStatus.COMPLETED);
            showRepository.save(show);
            log.info("Automatically completed show {} (started: {}, duration: {} min, ended: {})",
                    showId, showStartDateTime, durationMinutes, showEndDateTime);
            return ShowCompletionResult.COMPLETED;
        }

        return ShowCompletionResult.SKIPPED;
    }
}
