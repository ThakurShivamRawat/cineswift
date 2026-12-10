package com.cineswift.movie.internal.service;

import com.cineswift.common.dto.PageResponse;
import com.cineswift.common.exception.ConflictException;
import com.cineswift.common.exception.ServiceUnavailableException;
import com.cineswift.common.util.DatabaseConstraintUtils;
import com.cineswift.movie.api.dto.CreateMovieRequest;
import com.cineswift.movie.api.dto.GenreResponse;
import com.cineswift.movie.api.dto.MovieResponse;
import com.cineswift.movie.api.dto.UpdateMovieRequest;
import com.cineswift.movie.api.exception.GenreNotFoundException;
import com.cineswift.movie.api.exception.MovieDependencyConflictException;
import com.cineswift.movie.api.exception.MovieNotFoundException;
import com.cineswift.movie.api.model.GenreStatus;
import com.cineswift.movie.api.model.MovieReleaseStatus;
import com.cineswift.movie.api.model.MovieStatus;
import com.cineswift.movie.api.service.MovieService;
import com.cineswift.movie.api.spi.MovieDeactivationGuard;
import com.cineswift.movie.internal.cloudinary.CloudinaryStorageClient;
import com.cineswift.movie.internal.mapper.MovieMapper;
import com.cineswift.movie.internal.model.Genre;
import com.cineswift.movie.internal.model.Movie;
import com.cineswift.movie.internal.model.MoviePoster;
import com.cineswift.movie.internal.model.MovieRelease;
import com.cineswift.movie.internal.repository.GenreRepository;
import com.cineswift.movie.internal.repository.MovieProjectionRepository;
import com.cineswift.movie.internal.repository.MovieReleaseRepository;
import com.cineswift.movie.internal.repository.MovieRepository;
import com.cineswift.movie.internal.validation.PosterUrlValidator;
import com.cineswift.movie.internal.validation.YouTubeTrailerValidator;
import com.cineswift.movie.api.dto.MovieShowItemResponse;
import com.cineswift.movie.api.dto.MovieTheatreShowsResponse;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class MovieServiceImpl implements MovieService {

    private final MovieRepository movieRepository;
    private final MovieReleaseRepository movieReleaseRepository;
    private final GenreRepository genreRepository;
    private final MovieProjectionRepository movieProjectionRepository;
    private final MovieMapper movieMapper;
    private final PosterUrlValidator posterUrlValidator;
    private final YouTubeTrailerValidator youtubeTrailerValidator;
    private final YouTubeTrailerService youtubeTrailerService;
    private final MovieDeactivationGuard movieDeactivationGuard;
    private final CloudinaryStorageClient cloudinaryStorageClient;

    @PersistenceContext
    private EntityManager entityManager;

    private void refreshIfPresent(Object entity) {
        if (entityManager != null && entity != null) {
            try {
                entityManager.refresh(entity);
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    @Transactional
    public MovieResponse createMovie(CreateMovieRequest request) {
        String title = request.getMovieTitle() != null ? request.getMovieTitle().trim() : "";
        if (title.isEmpty()) {
            throw new IllegalArgumentException("Movie title cannot be empty");
        }

        String description = request.getMovieDescription() != null
                ? request.getMovieDescription().trim()
                : null;

        Set<String> posters = request.getPosterUrls() != null
                ? new HashSet<>(request.getPosterUrls())
                : new HashSet<>();
        posterUrlValidator.validatePosterUrls(posters);

        Set<String> trailers = new HashSet<>();
        if (request.getTrailerUrls() != null && !request.getTrailerUrls().isEmpty()) {
            trailers = youtubeTrailerValidator.normalizeAndDeduplicate(request.getTrailerUrls());
            List<String> videoIds = trailers.stream()
                    .map(youtubeTrailerValidator::extractVideoId)
                    .toList();
            youtubeTrailerService.validateTrailersAvailable(videoIds);
        }

        Set<Genre> genres = new HashSet<>();
        if (request.getGenreIds() != null && !request.getGenreIds().isEmpty()) {
            List<Genre> found = genreRepository.findAllById(request.getGenreIds());
            if (found.size() != request.getGenreIds().size()) {
                Set<Long> foundIds = found.stream()
                        .map(Genre::getGenreId)
                        .collect(Collectors.toSet());
                Long missingId = request.getGenreIds().stream()
                        .filter(id -> !foundIds.contains(id))
                        .findFirst()
                        .orElse(null);
                throw new GenreNotFoundException(missingId);
            }
            for (Genre genre : found) {
                if (genre.getGenreStatus() == GenreStatus.INACTIVE) {
                    throw new ConflictException("Cannot create movie with inactive genre: " + genre.getGenreName());
                }
            }
            genres.addAll(found);
        }

        Movie movie = Movie.builder()
                .movieTitle(title)
                .movieDescription(description)
                .movieStatus(MovieStatus.ACTIVE)
                .posterUrls(posters)
                .trailerUrls(trailers)
                .genres(genres)
                .build();

        Movie saved = movieRepository.save(movie);
        log.info("Created movie id: {}, title: {}", saved.getMovieId(), saved.getMovieTitle());
        return movieMapper.toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public MovieResponse getMovieById(Long movieId) {
        Movie movie = movieRepository.findById(movieId)
                .orElseThrow(() -> new MovieNotFoundException(movieId));
        return movieMapper.toResponse(movie);
    }

    @Override
    @Transactional(readOnly = true)
    public MovieResponse getPublicMovie(Long movieId, boolean isAdmin) {
        Movie movie = movieRepository.findById(movieId)
                .orElseThrow(() -> new MovieNotFoundException(movieId));
        if (!isAdmin && movie.getMovieStatus() != MovieStatus.ACTIVE) {
            throw new MovieNotFoundException(movieId);
        }
        MovieResponse response = movieMapper.toResponse(movie);
        sanitizeMovieGenres(response, isAdmin);
        return response;
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<MovieResponse> getMovies(int page, int size, MovieStatus status, boolean isAdmin) {
        return getMovies(page, size, status, null, isAdmin, "movieTitle", "ASC");
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<MovieResponse> getMovies(int page, int size, MovieStatus status, boolean isAdmin, String sortBy, String sortDir) {
        return getMovies(page, size, status, null, isAdmin, sortBy, sortDir);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<MovieResponse> getMovies(int page, int size, MovieStatus status, Long genreId, boolean isAdmin, String sortBy, String sortDir) {
        return getMovies(page, size, status, genreId, null, null, null, null, isAdmin, sortBy, sortDir);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<MovieResponse> getMovies(
            int page,
            int size,
            MovieStatus status,
            Long genreId,
            String search,
            Long languageId,
            Long certificateId,
            Long projectionId,
            boolean isAdmin,
            String sortBy,
            String sortDir) {
        if (page < 0) {
            throw new IllegalArgumentException("Page index must not be negative");
        }
        if (size < 1 || size > 100) {
            throw new IllegalArgumentException("Page size must be between 1 and 100");
        }

        if (genreId != null) {
            Genre genre = genreRepository.findById(genreId)
                    .orElseThrow(() -> new GenreNotFoundException(genreId));
            if (!isAdmin && genre.getGenreStatus() == GenreStatus.INACTIVE) {
                throw new GenreNotFoundException(genreId);
            }
        }

        Sort.Direction direction = "DESC".equalsIgnoreCase(sortDir) ? Sort.Direction.DESC : Sort.Direction.ASC;
        Sort sort = Sort.by(direction, sortBy);
        if (!"movieId".equals(sortBy)) {
            sort = sort.and(Sort.by(Sort.Direction.ASC, "movieId"));
        }
        PageRequest pageRequest = PageRequest.of(page, size, sort);

        Specification<Movie> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (!isAdmin) {
                predicates.add(cb.equal(root.get("movieStatus"), MovieStatus.ACTIVE));
            } else if (status != null) {
                predicates.add(cb.equal(root.get("movieStatus"), status));
            }

            if (search != null && !search.trim().isEmpty()) {
                predicates.add(cb.like(cb.lower(root.get("movieTitle")), "%" + search.trim().toLowerCase() + "%"));
            }

            if (genreId != null) {
                Subquery<Long> genreSubquery = query.subquery(Long.class);
                Root<Movie> subMovie = genreSubquery.correlate(root);
                Join<Movie, Genre> genreJoin = subMovie.join("genres");
                List<Predicate> genrePreds = new ArrayList<>();
                genrePreds.add(cb.equal(genreJoin.get("genreId"), genreId));
                if (!isAdmin) {
                    genrePreds.add(cb.equal(genreJoin.get("genreStatus"), GenreStatus.ACTIVE));
                }
                genreSubquery.select(cb.literal(1L)).where(genrePreds.toArray(new Predicate[0]));
                predicates.add(cb.exists(genreSubquery));
            }

            if (languageId != null || certificateId != null) {
                Subquery<Long> relSubquery = query.subquery(Long.class);
                Root<MovieRelease> relRoot = relSubquery.from(MovieRelease.class);
                List<Predicate> relPreds = new ArrayList<>();
                relPreds.add(cb.equal(relRoot.get("movie").get("movieId"), root.get("movieId")));
                if (!isAdmin) {
                    relPreds.add(cb.equal(relRoot.get("releaseStatus"), MovieReleaseStatus.ACTIVE));
                }
                if (languageId != null) {
                    relPreds.add(cb.equal(relRoot.get("language").get("languageId"), languageId));
                }
                if (certificateId != null) {
                    relPreds.add(cb.equal(relRoot.get("certificate").get("certificateId"), certificateId));
                }
                relSubquery.select(cb.literal(1L)).where(relPreds.toArray(new Predicate[0]));
                predicates.add(cb.exists(relSubquery));
            }

            if (projectionId != null) {
                Subquery<Long> projSubquery = query.subquery(Long.class);
                Root<com.cineswift.movie.internal.model.MovieProjection> mpRoot = projSubquery.from(com.cineswift.movie.internal.model.MovieProjection.class);
                projSubquery.select(cb.literal(1L)).where(
                        cb.equal(mpRoot.get("movie").get("movieId"), root.get("movieId")),
                        cb.equal(mpRoot.get("projection").get("projectionId"), projectionId)
                );
                predicates.add(cb.exists(projSubquery));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<Movie> moviePage = movieRepository.findAll(spec, pageRequest);

        List<MovieResponse> responses = moviePage.getContent().stream()
                .map(movieMapper::toResponse)
                .peek(r -> sanitizeMovieGenres(r, isAdmin))
                .toList();

        return PageResponse.<MovieResponse>builder()
                .content(responses)
                .page(moviePage.getNumber())
                .size(moviePage.getSize())
                .totalElements(moviePage.getTotalElements())
                .totalPages(moviePage.getTotalPages())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<MovieResponse> getAllMovies() {
        return movieMapper.toResponseList(movieRepository.findAll());
    }

    @Override
    @Transactional
    public MovieResponse updateMovie(Long movieId, UpdateMovieRequest request) {
        Movie movie = movieRepository.findById(movieId)
                .orElseThrow(() -> new MovieNotFoundException(movieId));

        if (request.getMovieTitle() != null) {
            String title = request.getMovieTitle().trim();
            if (title.isEmpty()) {
                throw new IllegalArgumentException("Movie title cannot be empty");
            }
            movie.setMovieTitle(title);
        }

        if (request.getMovieDescription() != null) {
            movie.setMovieDescription(request.getMovieDescription().trim());
        }

        if (request.getPosterUrls() != null) {
            Set<String> incomingUrls = new HashSet<>(request.getPosterUrls());

            List<MoviePoster> removedPosters = movie.getPosters().stream()
                    .filter(p -> !incomingUrls.contains(p.getPosterUrl()))
                    .toList();

            List<String> cloudinaryIdsToDelete = removedPosters.stream()
                    .map(MoviePoster::getCloudinaryPublicId)
                    .filter(id -> id != null && !id.isBlank())
                    .toList();

            if (!cloudinaryIdsToDelete.isEmpty() && !cloudinaryStorageClient.isEnabled()) {
                throw new ServiceUnavailableException("Cloudinary poster storage integration is disabled");
            }

            Set<String> existingUrls = movie.getPosters().stream()
                    .map(MoviePoster::getPosterUrl)
                    .collect(Collectors.toSet());

            Set<String> newlyAddedUrls = incomingUrls.stream()
                    .filter(url -> !existingUrls.contains(url))
                    .collect(Collectors.toSet());

            posterUrlValidator.validatePosterUrls(newlyAddedUrls);

            if (!cloudinaryIdsToDelete.isEmpty() && TransactionSynchronizationManager.isActualTransactionActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        for (String publicId : cloudinaryIdsToDelete) {
                            try {
                                cloudinaryStorageClient.deleteImage(publicId);
                            } catch (Exception e) {
                                log.warn("Failed to delete removed Cloudinary asset {} after movie update: {}", publicId, e.getMessage());
                            }
                        }
                    }
                });
            }

            movie.getPosters().removeIf(p -> !incomingUrls.contains(p.getPosterUrl()));
            Set<String> remainingUrls = movie.getPosters().stream()
                    .map(MoviePoster::getPosterUrl)
                    .collect(Collectors.toSet());

            for (String url : incomingUrls) {
                if (!remainingUrls.contains(url)) {
                    movie.addPoster(MoviePoster.builder().posterUrl(url).build());
                }
            }
        }

        if (request.getTrailerUrls() != null) {
            if (request.getTrailerUrls().isEmpty()) {
                movie.getTrailerUrls().clear();
            } else {
                Set<String> normalized = youtubeTrailerValidator.normalizeAndDeduplicate(request.getTrailerUrls());
                List<String> videoIds = normalized.stream()
                        .map(youtubeTrailerValidator::extractVideoId)
                        .toList();
                youtubeTrailerService.validateTrailersAvailable(videoIds);
                movie.getTrailerUrls().clear();
                movie.getTrailerUrls().addAll(normalized);
            }
        }

        if (request.getGenreIds() != null) {
            if (request.getGenreIds().isEmpty()) {
                movie.getGenres().clear();
            } else {
                List<Genre> found = genreRepository.findAllById(request.getGenreIds());
                if (found.size() != request.getGenreIds().size()) {
                    Set<Long> foundIds = found.stream()
                            .map(Genre::getGenreId)
                            .collect(Collectors.toSet());
                    Long missingId = request.getGenreIds().stream()
                            .filter(id -> !foundIds.contains(id))
                            .findFirst()
                            .orElse(null);
                    throw new GenreNotFoundException(missingId);
                }
                Set<Long> existingGenreIds = movie.getGenres().stream()
                        .map(Genre::getGenreId)
                        .collect(Collectors.toSet());
                for (Genre genre : found) {
                    if (genre.getGenreStatus() == GenreStatus.INACTIVE && !existingGenreIds.contains(genre.getGenreId())) {
                        throw new ConflictException("Cannot associate inactive genre: " + genre.getGenreName());
                    }
                }

                movie.getGenres().clear();
                movie.getGenres().addAll(found);
            }
        }

        Movie updated = movieRepository.save(movie);
        log.info("Updated movie id: {}, title: {}", updated.getMovieId(), updated.getMovieTitle());
        return movieMapper.toResponse(updated);
    }

    @Override
    @Transactional
    public void deleteMovie(Long movieId) {
        Movie movie = movieRepository.findById(movieId)
                .orElseThrow(() -> new MovieNotFoundException(movieId));

        if (movieReleaseRepository.existsByIdMovieId(movieId)) {
            throw new MovieDependencyConflictException(movieId);
        }

        List<String> cloudinaryIdsToDelete = movie.getPosters().stream()
                .map(MoviePoster::getCloudinaryPublicId)
                .filter(id -> id != null && !id.isBlank())
                .toList();

        if (!cloudinaryIdsToDelete.isEmpty() && !cloudinaryStorageClient.isEnabled()) {
            throw new ServiceUnavailableException("Cloudinary poster storage integration is disabled");
        }

        if (!cloudinaryIdsToDelete.isEmpty() && TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    for (String publicId : cloudinaryIdsToDelete) {
                        try {
                            cloudinaryStorageClient.deleteImage(publicId);
                        } catch (Exception e) {
                            log.warn("Failed to delete Cloudinary asset {} after movie deletion: {}", publicId, e.getMessage());
                        }
                    }
                }
            });
        }

        try {
            movieProjectionRepository.deleteByIdMovieId(movieId);
            movieProjectionRepository.flush();
            movieRepository.delete(movie);
            movieRepository.flush();
            log.info("Deleted movie id: {}", movieId);
        } catch (DataIntegrityViolationException ex) {
            if (DatabaseConstraintUtils.isConstraintViolation(ex, "fk_shows_movie_projection", "fk_movie_projection_movie")) {
                throw new MovieDependencyConflictException("Cannot delete movie with id " + movieId + " because existing shows reference its projections", ex);
            }
            throw ex;
        }
    }

    @Override
    @Transactional
    public void deactivateMovie(Long movieId) {
        Movie movie = movieRepository.findByIdForUpdate(movieId)
                .or(() -> movieRepository.findById(movieId))
                .orElseThrow(() -> new MovieNotFoundException(movieId));
        refreshIfPresent(movie);

        if (movie.getMovieStatus() == MovieStatus.INACTIVE) {
            return;
        }

        List<MovieRelease> releases = movieReleaseRepository.findByMovieIdForUpdate(movieId);
        for (MovieRelease rel : releases) {
            refreshIfPresent(rel);
        }

        if (movieDeactivationGuard != null) {
            movieDeactivationGuard.validateCanDeactivateMovie(movieId);
        }

        movie.setMovieStatus(MovieStatus.INACTIVE);
        movieRepository.save(movie);

        for (MovieRelease release : releases) {
            if (release.getReleaseStatus() == MovieReleaseStatus.ACTIVE) {
                release.setReleaseStatus(MovieReleaseStatus.INACTIVE);
                movieReleaseRepository.save(release);
            }
        }

        log.info("Deactivated movie id: {} and cascaded INACTIVE to active releases", movieId);
    }

    @Override
    @Transactional
    public MovieResponse reactivateMovie(Long movieId) {
        Movie movie = movieRepository.findByIdForUpdate(movieId)
                .or(() -> movieRepository.findById(movieId))
                .orElseThrow(() -> new MovieNotFoundException(movieId));
        refreshIfPresent(movie);

        movie.setMovieStatus(MovieStatus.ACTIVE);
        Movie saved = movieRepository.save(movie);
        log.info("Reactivated movie id: {}", movieId);
        return movieMapper.toResponse(saved);
    }

    @Override
    @Transactional
    public MovieResponse lockMovieForShare(Long movieId) {
        Movie movie = movieRepository.findByIdForShare(movieId)
                .or(() -> movieRepository.findById(movieId))
                .orElseThrow(() -> new MovieNotFoundException(movieId));
        refreshIfPresent(movie);
        if (movie.getMovieStatus() != MovieStatus.ACTIVE) {
            throw new ConflictException("Movie " + movieId + " is " + movie.getMovieStatus());
        }
        return movieMapper.toResponse(movie);
    }

    @Override
    @Transactional
    public MovieResponse lockMovieForUpdate(Long movieId) {
        Movie movie = movieRepository.findByIdForUpdate(movieId)
                .or(() -> movieRepository.findById(movieId))
                .orElseThrow(() -> new MovieNotFoundException(movieId));
        refreshIfPresent(movie);
        return movieMapper.toResponse(movie);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<MovieTheatreShowsResponse> getMovieShowsGroupedByTheatre(
            Long movieId, String city, LocalDate showDate, int page, int size, boolean isAdmin) {
        if (movieId == null) {
            throw new IllegalArgumentException("Movie ID must not be null");
        }
        if (page < 0) {
            throw new IllegalArgumentException("Page index must not be negative");
        }
        if (size < 1 || size > 100) {
            throw new IllegalArgumentException("Page size must be between 1 and 100");
        }

        Movie movie = movieRepository.findById(movieId)
                .orElseThrow(() -> new MovieNotFoundException(movieId));

        if (!isAdmin && movie.getMovieStatus() != MovieStatus.ACTIVE) {
            throw new MovieNotFoundException(movieId);
        }

        LocalDate effectiveDate = showDate != null
                ? showDate
                : LocalDate.now(ZoneId.of("Asia/Kolkata"));

        String baseWhere = """
                WHERE s.movie_id = :movieId
                  AND s.show_date = :showDate
                  AND (:isAdmin = true OR s.show_status = 'SCHEDULED')
                  AND (:isAdmin = true OR a.auditorium_status = 'ACTIVE')
                  AND (:isAdmin = true OR t.theatre_status = 'ACTIVE')
                  AND (:isAdmin = true OR sc.schedule_status = 'ACTIVE')
                  AND (:isAdmin = true OR mr.release_status = 'ACTIVE')
                """;
        if (city != null && !city.trim().isEmpty()) {
            baseWhere += " AND LOWER(t.city) = LOWER(:city) ";
        }

        String countSql = """
                SELECT COUNT(DISTINCT t.theatre_id)
                FROM shows s
                JOIN auditoriums a ON s.auditorium_id = a.auditorium_id
                JOIN theatres t ON a.theatre_id = t.theatre_id
                JOIN schedules sc ON s.schedule_id = sc.schedule_id
                JOIN movie_releases mr ON s.movie_id = mr.movie_id AND s.movie_release_id = mr.movie_release_id
                """ + baseWhere;

        var countQuery = entityManager.createNativeQuery(countSql);
        countQuery.setParameter("movieId", movieId);
        countQuery.setParameter("showDate", effectiveDate);
        countQuery.setParameter("isAdmin", isAdmin);
        if (city != null && !city.trim().isEmpty()) {
            countQuery.setParameter("city", city.trim());
        }
        long totalElements = ((Number) countQuery.getSingleResult()).longValue();

        int totalPages = size > 0 ? (int) Math.ceil((double) totalElements / size) : 0;
        if (totalElements == 0) {
            return PageResponse.<MovieTheatreShowsResponse>builder()
                    .content(List.of())
                    .page(page)
                    .size(size)
                    .totalElements(0)
                    .totalPages(0)
                    .build();
        }

        String theatreIdSql = """
                SELECT DISTINCT t.theatre_id
                FROM shows s
                JOIN auditoriums a ON s.auditorium_id = a.auditorium_id
                JOIN theatres t ON a.theatre_id = t.theatre_id
                JOIN schedules sc ON s.schedule_id = sc.schedule_id
                JOIN movie_releases mr ON s.movie_id = mr.movie_id AND s.movie_release_id = mr.movie_release_id
                """ + baseWhere + """
                ORDER BY t.theatre_id ASC
                """;

        var theatreQuery = entityManager.createNativeQuery(theatreIdSql);
        theatreQuery.setParameter("movieId", movieId);
        theatreQuery.setParameter("showDate", effectiveDate);
        theatreQuery.setParameter("isAdmin", isAdmin);
        if (city != null && !city.trim().isEmpty()) {
            theatreQuery.setParameter("city", city.trim());
        }
        theatreQuery.setFirstResult(page * size);
        theatreQuery.setMaxResults(size);

        @SuppressWarnings("unchecked")
        List<Number> theatreIdNumbers = (List<Number>) theatreQuery.getResultList();
        List<Long> pagedTheatreIds = theatreIdNumbers.stream().map(Number::longValue).toList();

        if (pagedTheatreIds.isEmpty()) {
            return PageResponse.<MovieTheatreShowsResponse>builder()
                    .content(List.of())
                    .page(page)
                    .size(size)
                    .totalElements(totalElements)
                    .totalPages(totalPages)
                    .build();
        }

        String showsSql = """
                SELECT 
                    s.show_id, s.auditorium_id, s.projection_id, s.show_date, s.show_start_time, s.show_status,
                    a.auditorium_name, t.theatre_id, t.theatre_name, t.city, t.locality, t.address_line,
                    p.projection_name
                FROM shows s
                JOIN auditoriums a ON s.auditorium_id = a.auditorium_id
                JOIN theatres t ON a.theatre_id = t.theatre_id
                JOIN schedules sc ON s.schedule_id = sc.schedule_id
                JOIN movie_releases mr ON s.movie_id = mr.movie_id AND s.movie_release_id = mr.movie_release_id
                JOIN projections p ON s.projection_id = p.projection_id
                WHERE s.movie_id = :movieId
                  AND s.show_date = :showDate
                  AND t.theatre_id IN (:theatreIds)
                  AND (:isAdmin = true OR s.show_status = 'SCHEDULED')
                  AND (:isAdmin = true OR a.auditorium_status = 'ACTIVE')
                  AND (:isAdmin = true OR t.theatre_status = 'ACTIVE')
                  AND (:isAdmin = true OR sc.schedule_status = 'ACTIVE')
                  AND (:isAdmin = true OR mr.release_status = 'ACTIVE')
                ORDER BY t.theatre_id ASC, s.show_start_time ASC, s.show_id ASC
                """;

        var showsQuery = entityManager.createNativeQuery(showsSql);
        showsQuery.setParameter("movieId", movieId);
        showsQuery.setParameter("showDate", effectiveDate);
        showsQuery.setParameter("theatreIds", pagedTheatreIds);
        showsQuery.setParameter("isAdmin", isAdmin);

        @SuppressWarnings("unchecked")
        List<Object[]> rows = (List<Object[]>) showsQuery.getResultList();

        Map<Long, MovieTheatreShowsResponse> theatreMap = new LinkedHashMap<>();
        for (Long tId : pagedTheatreIds) {
            theatreMap.put(tId, null);
        }

        for (Object[] row : rows) {
            Long showId = ((Number) row[0]).longValue();
            Long auditoriumId = ((Number) row[1]).longValue();
            Long projectionId = ((Number) row[2]).longValue();
            LocalDate sDate = row[3] instanceof java.sql.Date
                    ? ((java.sql.Date) row[3]).toLocalDate()
                    : (LocalDate) row[3];
            LocalTime sStartTime = row[4] instanceof java.sql.Time
                    ? ((java.sql.Time) row[4]).toLocalTime()
                    : (LocalTime) row[4];
            String sStatusStr = (String) row[5];
            String audiName = (String) row[6];
            Long tId = ((Number) row[7]).longValue();
            String tName = (String) row[8];
            String tCity = (String) row[9];
            String tLocality = (String) row[10];
            String tAddress = (String) row[11];
            String projName = (String) row[12];

            MovieShowItemResponse showItem = MovieShowItemResponse.builder()
                    .showId(showId)
                    .auditoriumId(auditoriumId)
                    .auditoriumName(audiName)
                    .projectionId(projectionId)
                    .projectionFormat(projName)
                    .showDate(sDate)
                    .showStartTime(sStartTime)
                    .showStatus(sStatusStr)
                    .build();

            MovieTheatreShowsResponse group = theatreMap.get(tId);
            if (group == null) {
                group = MovieTheatreShowsResponse.builder()
                        .theatreId(tId)
                        .theatreName(tName)
                        .city(tCity)
                        .locality(tLocality)
                        .addressLine(tAddress)
                        .shows(new ArrayList<>())
                        .build();
                theatreMap.put(tId, group);
            }
            group.getShows().add(showItem);
        }

        List<MovieTheatreShowsResponse> content = theatreMap.values().stream()
                .filter(Objects::nonNull)
                .toList();

        return PageResponse.<MovieTheatreShowsResponse>builder()
                .content(content)
                .page(page)
                .size(size)
                .totalElements(totalElements)
                .totalPages(totalPages)
                .build();
    }

    private void sanitizeMovieGenres(MovieResponse response, boolean isAdmin) {
        if (!isAdmin && response != null && response.getGenres() != null) {
            Set<GenreResponse> activeGenres = response.getGenres().stream()
                    .filter(g -> g.getGenreStatus() == GenreStatus.ACTIVE)
                    .collect(Collectors.toSet());
            response.setGenres(activeGenres);
        }
    }
}
