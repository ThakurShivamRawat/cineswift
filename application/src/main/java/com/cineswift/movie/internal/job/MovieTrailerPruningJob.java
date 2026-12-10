package com.cineswift.movie.internal.job;

import com.cineswift.movie.internal.model.Movie;
import com.cineswift.movie.internal.repository.MovieRepository;
import com.cineswift.movie.internal.service.YouTubeTrailerService;
import com.cineswift.movie.internal.validation.YouTubeTrailerValidator;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

@Component
@Slf4j
public class MovieTrailerPruningJob {

    private final MovieRepository movieRepository;
    private final YouTubeTrailerService youtubeTrailerService;
    private final YouTubeTrailerValidator youtubeTrailerValidator;
    private final TransactionTemplate readOnlyTransactionTemplate;
    private final TransactionTemplate requiresNewTransactionTemplate;

    @PersistenceContext
    private EntityManager entityManager;

    public MovieTrailerPruningJob(
            MovieRepository movieRepository,
            YouTubeTrailerService youtubeTrailerService,
            YouTubeTrailerValidator youtubeTrailerValidator,
            PlatformTransactionManager transactionManager) {
        this.movieRepository = movieRepository;
        this.youtubeTrailerService = youtubeTrailerService;
        this.youtubeTrailerValidator = youtubeTrailerValidator;

        this.readOnlyTransactionTemplate = new TransactionTemplate(transactionManager);
        this.readOnlyTransactionTemplate.setReadOnly(true);

        this.requiresNewTransactionTemplate = new TransactionTemplate(transactionManager);
        this.requiresNewTransactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public record TrailerBatch(Map<String, Set<Long>> videoIdToMovieIds, boolean hasNext) {}

    @Scheduled(cron = "${cineswift.youtube.validation-cron:0 0 3 * * *}")
    public void pruneUnavailableTrailers() {
        log.info("Starting scheduled YouTube trailer pruning job...");
        int pageSize = 50;
        int pageNumber = 0;
        boolean hasNext;

        do {
            final int currentPage = pageNumber;
            TrailerBatch batch = readOnlyTransactionTemplate.execute(status -> {
                Page<Movie> page = movieRepository.findAll(PageRequest.of(currentPage, pageSize));
                if (page.isEmpty()) {
                    return new TrailerBatch(Map.of(), false);
                }

                Map<String, Set<Long>> videoIdToMovieIds = new HashMap<>();
                for (Movie movie : page.getContent()) {
                    if (movie.getTrailerUrls() != null && !movie.getTrailerUrls().isEmpty()) {
                        for (String trailerUrl : movie.getTrailerUrls()) {
                            try {
                                String videoId = youtubeTrailerValidator.extractVideoId(trailerUrl);
                                videoIdToMovieIds.computeIfAbsent(videoId, k -> new HashSet<>()).add(movie.getMovieId());
                            } catch (Exception ex) {
                                log.warn("Could not extract video ID from stored trailer '{}' for movie {}: {}",
                                        trailerUrl, movie.getMovieId(), ex.getMessage());
                            }
                        }
                    }
                }
                return new TrailerBatch(videoIdToMovieIds, page.hasNext());
            });

            if (batch == null) {
                break;
            }

            hasNext = batch.hasNext();
            Map<String, Set<Long>> videoIdToMovieIds = batch.videoIdToMovieIds();

            if (!videoIdToMovieIds.isEmpty()) {
                // External API call: zero database transaction or lock held
                Set<String> unavailableIds = youtubeTrailerService.findConfirmedUnavailableVideoIds(videoIdToMovieIds.keySet());

                if (!unavailableIds.isEmpty()) {
                    log.info("Found {} confirmed unavailable YouTube video ID(s): {}", unavailableIds.size(), unavailableIds);
                    Set<Long> affectedMovieIds = new HashSet<>();
                    for (String unavailId : unavailableIds) {
                        Set<Long> mIds = videoIdToMovieIds.get(unavailId);
                        if (mIds != null) {
                            affectedMovieIds.addAll(mIds);
                        }
                    }

                    for (Long movieId : affectedMovieIds) {
                        try {
                            requiresNewTransactionTemplate.executeWithoutResult(status ->
                                    pruneTrailersForMovie(movieId, unavailableIds)
                            );
                        } catch (Exception ex) {
                            log.error("Failed to prune unavailable trailers for movie {}: {}", movieId, ex.getMessage(), ex);
                        }
                    }
                }
            }

            pageNumber++;
        } while (hasNext);

        log.info("Scheduled YouTube trailer pruning job completed.");
    }

    public void pruneTrailersForMovie(Long movieId, Set<String> confirmedUnavailableIds) {
        Movie movie = movieRepository.findByIdForUpdate(movieId).orElse(null);
        if (movie == null) {
            return;
        }

        if (entityManager != null) {
            try {
                entityManager.refresh(movie);
            } catch (Exception ignored) {
            }
        }

        if (movie.getTrailerUrls() == null || movie.getTrailerUrls().isEmpty()) {
            return;
        }

        Set<String> currentTrailers = new HashSet<>(movie.getTrailerUrls());
        boolean modified = false;

        for (String trailerUrl : currentTrailers) {
            try {
                String videoId = youtubeTrailerValidator.extractVideoId(trailerUrl);
                if (confirmedUnavailableIds.contains(videoId)) {
                    movie.getTrailerUrls().remove(trailerUrl);
                    modified = true;
                    log.info("Pruned confirmed unavailable trailer URL '{}' (videoId: {}) from movie id: {}",
                            trailerUrl, videoId, movieId);
                }
            } catch (Exception ignored) {
            }
        }

        if (modified) {
            movie.setUpdatedAt(Instant.now());
            movieRepository.save(movie);
        }
    }
}
