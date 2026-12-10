package com.cineswift.movie.internal.service;

import com.cineswift.common.exception.ConflictException;
import com.cineswift.common.util.DatabaseConstraintUtils;
import com.cineswift.movie.api.dto.CreateMovieReleaseRequest;
import com.cineswift.movie.api.dto.MovieReleaseResponse;
import com.cineswift.movie.api.dto.UpdateMovieReleaseRequest;
import com.cineswift.movie.api.exception.CertificateNotFoundException;
import com.cineswift.movie.api.exception.DuplicateMovieReleaseException;
import com.cineswift.movie.api.exception.LanguageNotFoundException;
import com.cineswift.movie.api.exception.MovieNotFoundException;
import com.cineswift.movie.api.exception.MovieReleaseDependencyConflictException;
import com.cineswift.movie.api.exception.MovieReleaseNotFoundException;
import com.cineswift.movie.api.model.CertificateStatus;
import com.cineswift.movie.api.model.LanguageStatus;
import com.cineswift.movie.api.model.MovieReleaseStatus;
import com.cineswift.movie.api.model.MovieStatus;
import com.cineswift.movie.api.service.MovieReleaseService;
import com.cineswift.movie.api.spi.MovieDeactivationGuard;
import com.cineswift.movie.internal.mapper.MovieReleaseMapper;
import com.cineswift.movie.internal.model.Certificate;
import com.cineswift.movie.internal.model.Language;
import com.cineswift.movie.internal.model.Movie;
import com.cineswift.movie.internal.model.MovieRelease;
import com.cineswift.movie.internal.model.MovieReleaseId;
import com.cineswift.movie.internal.repository.CertificateRepository;
import com.cineswift.movie.internal.repository.LanguageRepository;
import com.cineswift.movie.internal.repository.MovieReleaseRepository;
import com.cineswift.movie.internal.repository.MovieRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class MovieReleaseServiceImpl implements MovieReleaseService {

    private final MovieRepository movieRepository;
    private final MovieReleaseRepository movieReleaseRepository;
    private final LanguageRepository languageRepository;
    private final CertificateRepository certificateRepository;
    private final MovieReleaseMapper movieReleaseMapper;
    private final MovieDeactivationGuard movieDeactivationGuard;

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
    public MovieReleaseResponse createMovieRelease(Long movieId, CreateMovieReleaseRequest request) {
        return createMovieRelease(movieId, request, false);
    }

    @Override
    @Transactional
    public MovieReleaseResponse createMovieRelease(Long movieId, CreateMovieReleaseRequest request, boolean isAdmin) {
        Movie movie = movieRepository.findByIdForShare(movieId)
                .or(() -> movieRepository.findById(movieId))
                .orElseThrow(() -> new MovieNotFoundException(movieId));
        refreshIfPresent(movie);

        if (movie.getMovieStatus() != MovieStatus.ACTIVE) {
            throw new ConflictException("Cannot create movie release: parent movie " + movieId + " is " + movie.getMovieStatus());
        }

        Language language = languageRepository.findById(request.getLanguageId())
                .orElseThrow(() -> new LanguageNotFoundException(request.getLanguageId()));

        if (language.getLanguageStatus() == LanguageStatus.INACTIVE) {
            throw new ConflictException("Cannot create movie release with inactive language: " + language.getLanguageName());
        }

        Certificate certificate = certificateRepository.findById(request.getCertificateId())
                .orElseThrow(() -> new CertificateNotFoundException(request.getCertificateId()));

        if (certificate.getCertificateStatus() == CertificateStatus.INACTIVE) {
            throw new ConflictException("Cannot create movie release with inactive certificate: " + certificate.getCertificateSymbol());
        }

        if (request.getMovieDuration() == null || request.getMovieDuration() <= 0) {
            throw new IllegalArgumentException("Movie duration must be greater than zero");
        }

        Long nextReleaseId = movieReleaseRepository.getNextReleaseId(movieId);
        MovieReleaseId id = new MovieReleaseId(movieId, nextReleaseId);

        MovieRelease release = MovieRelease.builder()
                .id(id)
                .movie(movie)
                .language(language)
                .certificate(certificate)
                .releaseStatus(MovieReleaseStatus.ACTIVE)
                .movieDuration(request.getMovieDuration())
                .releaseDate(request.getReleaseDate())
                .build();

        try {
            MovieRelease saved = movieReleaseRepository.saveAndFlush(release);
            log.info("Created movie release: movieId={}, releaseId={}", movieId, nextReleaseId);
            MovieReleaseResponse response = movieReleaseMapper.toResponse(saved);
            sanitizeReleaseLanguage(response, isAdmin);
            sanitizeReleaseCertificate(response, isAdmin);
            return response;
        } catch (DataIntegrityViolationException ex) {
            if (DatabaseConstraintUtils.isConstraintViolation(ex, "movie_releases_pkey")) {
                log.warn("Duplicate movie release insertion race: movieId={}, releaseId={}", movieId, nextReleaseId, ex);
                throw new DuplicateMovieReleaseException(movieId, nextReleaseId);
            }
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public MovieReleaseResponse getMovieRelease(Long movieId, Long movieReleaseId) {
        return getMovieRelease(movieId, movieReleaseId, false);
    }

    @Override
    @Transactional(readOnly = true)
    public MovieReleaseResponse getMovieRelease(Long movieId, Long movieReleaseId, boolean isAdmin) {
        if (!movieRepository.existsById(movieId)) {
            throw new MovieNotFoundException(movieId);
        }

        MovieRelease release = movieReleaseRepository.findByIdMovieIdAndIdMovieReleaseId(movieId, movieReleaseId)
                .orElseThrow(() -> new MovieReleaseNotFoundException(movieId, movieReleaseId));

        if (!isAdmin && release.getReleaseStatus() == MovieReleaseStatus.INACTIVE) {
            throw new MovieReleaseNotFoundException(movieId, movieReleaseId);
        }

        MovieReleaseResponse response = movieReleaseMapper.toResponse(release);
        sanitizeReleaseLanguage(response, isAdmin);
        sanitizeReleaseCertificate(response, isAdmin);
        return response;
    }

    @Override
    @Transactional(readOnly = true)
    public List<MovieReleaseResponse> getReleasesForMovie(Long movieId) {
        return getReleasesForMovie(movieId, false);
    }

    @Override
    @Transactional(readOnly = true)
    public List<MovieReleaseResponse> getReleasesForMovie(Long movieId, boolean isAdmin) {
        if (!movieRepository.existsById(movieId)) {
            throw new MovieNotFoundException(movieId);
        }

        List<MovieRelease> releases = isAdmin
                ? movieReleaseRepository.findByIdMovieId(movieId)
                : movieReleaseRepository.findByIdMovieIdAndReleaseStatus(movieId, MovieReleaseStatus.ACTIVE);
        List<MovieReleaseResponse> responses = movieReleaseMapper.toResponseList(releases);
        for (MovieReleaseResponse response : responses) {
            sanitizeReleaseLanguage(response, isAdmin);
            sanitizeReleaseCertificate(response, isAdmin);
        }
        return responses;
    }

    @Override
    @Transactional
    public MovieReleaseResponse updateMovieRelease(Long movieId, Long movieReleaseId, UpdateMovieReleaseRequest request) {
        return updateMovieRelease(movieId, movieReleaseId, request, false);
    }

    @Override
    @Transactional
    public MovieReleaseResponse updateMovieRelease(Long movieId, Long movieReleaseId, UpdateMovieReleaseRequest request, boolean isAdmin) {
        if (!movieRepository.existsById(movieId)) {
            throw new MovieNotFoundException(movieId);
        }

        MovieRelease release = movieReleaseRepository.findByIdMovieIdAndIdMovieReleaseId(movieId, movieReleaseId)
                .orElseThrow(() -> new MovieReleaseNotFoundException(movieId, movieReleaseId));

        if (request.getLanguageId() != null) {
            Language language = languageRepository.findById(request.getLanguageId())
                    .orElseThrow(() -> new LanguageNotFoundException(request.getLanguageId()));

            if (language.getLanguageStatus() == LanguageStatus.INACTIVE &&
                    (release.getLanguage() == null || !release.getLanguage().getLanguageId().equals(language.getLanguageId()))) {
                throw new ConflictException("Cannot associate inactive language: " + language.getLanguageName());
            }
            release.setLanguage(language);
        }

        if (request.getCertificateId() != null) {
            Certificate certificate = certificateRepository.findById(request.getCertificateId())
                    .orElseThrow(() -> new CertificateNotFoundException(request.getCertificateId()));

            if (certificate.getCertificateStatus() == CertificateStatus.INACTIVE &&
                    (release.getCertificate() == null || !release.getCertificate().getCertificateId().equals(certificate.getCertificateId()))) {
                throw new ConflictException("Cannot associate inactive certificate: " + certificate.getCertificateSymbol());
            }
            release.setCertificate(certificate);
        }

        if (request.getMovieDuration() != null) {
            if (request.getMovieDuration() <= 0) {
                throw new IllegalArgumentException("Movie duration must be greater than zero");
            }
            if (!request.getMovieDuration().equals(release.getMovieDuration())) {
                throw new ConflictException(String.format(
                        "Movie duration is immutable once created. Current duration: %d, Requested: %d",
                        release.getMovieDuration(), request.getMovieDuration()));
            }
        }

        if (request.getReleaseDate() != null) {
            release.setReleaseDate(request.getReleaseDate());
        }

        MovieRelease updated = movieReleaseRepository.save(release);
        log.info("Updated movie release: movieId={}, releaseId={}", movieId, movieReleaseId);
        MovieReleaseResponse response = movieReleaseMapper.toResponse(updated);
        sanitizeReleaseLanguage(response, isAdmin);
        sanitizeReleaseCertificate(response, isAdmin);
        return response;
    }

    @Override
    @Transactional
    public void deleteMovieRelease(Long movieId, Long movieReleaseId) {
        if (!movieRepository.existsById(movieId)) {
            throw new MovieNotFoundException(movieId);
        }

        MovieRelease release = movieReleaseRepository.findByIdMovieIdAndIdMovieReleaseId(movieId, movieReleaseId)
                .orElseThrow(() -> new MovieReleaseNotFoundException(movieId, movieReleaseId));

        try {
            movieReleaseRepository.delete(release);
            movieReleaseRepository.flush();
            log.info("Deleted movie release: movieId={}, releaseId={}", movieId, movieReleaseId);
        } catch (DataIntegrityViolationException ex) {
            if (DatabaseConstraintUtils.isConstraintViolation(ex, "fk_shows_movie_release", "fk_schedule_movie_release_movie_release")) {
                throw new MovieReleaseDependencyConflictException(
                        String.format("Cannot delete movie release (%d, %d) because existing schedules or shows reference it", movieId, movieReleaseId), ex);
            }
            throw ex;
        }
    }

    @Override
    @Transactional
    public void deactivateMovieRelease(Long movieId, Long movieReleaseId) {
        Movie movie = movieRepository.findByIdForShare(movieId)
                .or(() -> movieRepository.findById(movieId))
                .orElseThrow(() -> new MovieNotFoundException(movieId));
        refreshIfPresent(movie);

        MovieRelease release = movieReleaseRepository.findByIdForUpdate(movieId, movieReleaseId)
                .or(() -> movieReleaseRepository.findByIdMovieIdAndIdMovieReleaseId(movieId, movieReleaseId))
                .orElseThrow(() -> new MovieReleaseNotFoundException(movieId, movieReleaseId));
        refreshIfPresent(release);

        if (release.getReleaseStatus() == MovieReleaseStatus.INACTIVE) {
            return;
        }

        if (movieDeactivationGuard != null) {
            movieDeactivationGuard.validateCanDeactivateRelease(movieId, movieReleaseId);
        }

        release.setReleaseStatus(MovieReleaseStatus.INACTIVE);
        movieReleaseRepository.save(release);
        log.info("Deactivated movie release: movieId={}, releaseId={}", movieId, movieReleaseId);
    }

    @Override
    @Transactional
    public MovieReleaseResponse reactivateMovieRelease(Long movieId, Long movieReleaseId) {
        return reactivateMovieRelease(movieId, movieReleaseId, false);
    }

    @Override
    @Transactional
    public MovieReleaseResponse reactivateMovieRelease(Long movieId, Long movieReleaseId, boolean isAdmin) {
        Movie movie = movieRepository.findByIdForShare(movieId)
                .or(() -> movieRepository.findById(movieId))
                .orElseThrow(() -> new MovieNotFoundException(movieId));
        refreshIfPresent(movie);

        if (movie.getMovieStatus() != MovieStatus.ACTIVE) {
            throw new ConflictException("Cannot reactivate movie release (" + movieId + ", " + movieReleaseId + "): parent movie is " + movie.getMovieStatus());
        }

        MovieRelease release = movieReleaseRepository.findByIdForUpdate(movieId, movieReleaseId)
                .or(() -> movieReleaseRepository.findByIdMovieIdAndIdMovieReleaseId(movieId, movieReleaseId))
                .orElseThrow(() -> new MovieReleaseNotFoundException(movieId, movieReleaseId));
        refreshIfPresent(release);

        if (release.getReleaseStatus() == MovieReleaseStatus.ACTIVE) {
            log.info("Movie release ({}, {}) is already ACTIVE, returning current entity", movieId, movieReleaseId);
            MovieReleaseResponse response = movieReleaseMapper.toResponse(release);
            sanitizeReleaseLanguage(response, isAdmin);
            sanitizeReleaseCertificate(response, isAdmin);
            return response;
        }

        if (release.getLanguage() == null) {
            throw new ConflictException("Cannot reactivate movie release (" + movieId + ", " + movieReleaseId + "): associated language is missing");
        }
        Language language = languageRepository.findById(release.getLanguage().getLanguageId())
                .orElseThrow(() -> new ConflictException("Cannot reactivate movie release (" + movieId + ", " + movieReleaseId + "): associated language is missing"));
        refreshIfPresent(language);
        if (language.getLanguageStatus() != LanguageStatus.ACTIVE) {
            throw new ConflictException("Cannot reactivate movie release (" + movieId + ", " + movieReleaseId + "): associated language is " + language.getLanguageStatus());
        }

        if (release.getCertificate() == null) {
            throw new ConflictException("Cannot reactivate movie release (" + movieId + ", " + movieReleaseId + "): associated certificate is missing");
        }
        Certificate certificate = certificateRepository.findById(release.getCertificate().getCertificateId())
                .orElseThrow(() -> new ConflictException("Cannot reactivate movie release (" + movieId + ", " + movieReleaseId + "): associated certificate is missing"));
        refreshIfPresent(certificate);
        if (certificate.getCertificateStatus() != CertificateStatus.ACTIVE) {
            throw new ConflictException("Cannot reactivate movie release (" + movieId + ", " + movieReleaseId + "): associated certificate is " + certificate.getCertificateStatus());
        }

        release.setReleaseStatus(MovieReleaseStatus.ACTIVE);
        MovieRelease saved = movieReleaseRepository.save(release);
        log.info("Reactivated movie release: movieId={}, releaseId={}", movieId, movieReleaseId);
        MovieReleaseResponse response = movieReleaseMapper.toResponse(saved);
        sanitizeReleaseLanguage(response, isAdmin);
        sanitizeReleaseCertificate(response, isAdmin);
        return response;
    }

    @Override
    @Transactional
    public MovieReleaseResponse lockMovieReleaseForShare(Long movieId, Long movieReleaseId) {
        MovieRelease release = movieReleaseRepository.findByIdForShare(movieId, movieReleaseId)
                .or(() -> movieReleaseRepository.findByIdMovieIdAndIdMovieReleaseId(movieId, movieReleaseId))
                .orElseThrow(() -> new MovieReleaseNotFoundException(movieId, movieReleaseId));
        refreshIfPresent(release);
        if (release.getReleaseStatus() != MovieReleaseStatus.ACTIVE) {
            throw new ConflictException("Movie release (" + movieId + ", " + movieReleaseId + ") is " + release.getReleaseStatus());
        }
        return movieReleaseMapper.toResponse(release);
    }

    @Override
    @Transactional
    public MovieReleaseResponse lockMovieReleaseForUpdate(Long movieId, Long movieReleaseId) {
        MovieRelease release = movieReleaseRepository.findByIdForUpdate(movieId, movieReleaseId)
                .or(() -> movieReleaseRepository.findByIdMovieIdAndIdMovieReleaseId(movieId, movieReleaseId))
                .orElseThrow(() -> new MovieReleaseNotFoundException(movieId, movieReleaseId));
        refreshIfPresent(release);
        return movieReleaseMapper.toResponse(release);
    }

    private void sanitizeReleaseLanguage(MovieReleaseResponse response, boolean isAdmin) {
        if (!isAdmin && response != null && response.getLanguage() != null) {
            if (response.getLanguage().getLanguageStatus() == LanguageStatus.INACTIVE) {
                response.setLanguage(null);
            }
        }
    }

    private void sanitizeReleaseCertificate(MovieReleaseResponse response, boolean isAdmin) {
        if (!isAdmin && response != null && response.getCertificate() != null) {
            if (response.getCertificate().getCertificateStatus() == CertificateStatus.INACTIVE) {
                response.setCertificate(null);
            }
        }
    }
}
