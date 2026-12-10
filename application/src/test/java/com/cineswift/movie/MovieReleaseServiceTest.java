package com.cineswift.movie;

import com.cineswift.common.exception.ConflictException;
import com.cineswift.movie.api.dto.CreateMovieReleaseRequest;
import com.cineswift.movie.api.dto.MovieReleaseResponse;
import com.cineswift.movie.api.dto.UpdateMovieReleaseRequest;
import com.cineswift.movie.api.exception.DuplicateMovieReleaseException;
import com.cineswift.movie.api.exception.MovieNotFoundException;
import com.cineswift.movie.api.exception.MovieReleaseDependencyConflictException;
import com.cineswift.movie.api.exception.MovieReleaseNotFoundException;
import com.cineswift.movie.api.model.CertificateStatus;
import com.cineswift.movie.api.model.LanguageStatus;
import com.cineswift.movie.api.model.MovieReleaseStatus;
import com.cineswift.movie.api.model.MovieStatus;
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
import com.cineswift.movie.internal.service.MovieReleaseServiceImpl;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MovieReleaseServiceTest {

    @Mock
    private MovieRepository movieRepository;

    @Mock
    private MovieReleaseRepository movieReleaseRepository;

    @Mock
    private LanguageRepository languageRepository;

    @Mock
    private CertificateRepository certificateRepository;

    @Mock
    private MovieReleaseMapper movieReleaseMapper;

    @InjectMocks
    private MovieReleaseServiceImpl movieReleaseService;

    @Test
    @DisplayName("createMovieRelease increments releaseId and saves")
    void createMovieReleaseSuccess() {
        Movie movie = Movie.builder().movieId(10L).build();
        Language lang = Language.builder().languageId(1L).languageName("English").build();
        Certificate cert = Certificate.builder().certificateId(2L).certificateSymbol("UA").build();

        CreateMovieReleaseRequest req = CreateMovieReleaseRequest.builder()
                .languageId(1L)
                .certificateId(2L)
                .movieDuration(140)
                .releaseDate(LocalDate.now())
                .build();

        MovieRelease saved = MovieRelease.builder()
                .id(new MovieReleaseId(10L, 1L))
                .movie(movie)
                .language(lang)
                .certificate(cert)
                .movieDuration(140)
                .build();

        MovieReleaseResponse res = MovieReleaseResponse.builder()
                .movieId(10L)
                .movieReleaseId(1L)
                .movieDuration(140)
                .build();

        when(movieRepository.findById(10L)).thenReturn(Optional.of(movie));
        when(languageRepository.findById(1L)).thenReturn(Optional.of(lang));
        when(certificateRepository.findById(2L)).thenReturn(Optional.of(cert));
        when(movieReleaseRepository.getNextReleaseId(10L)).thenReturn(1L);
        when(movieReleaseRepository.saveAndFlush(any(MovieRelease.class))).thenReturn(saved);
        when(movieReleaseMapper.toResponse(saved)).thenReturn(res);

        MovieReleaseResponse actual = movieReleaseService.createMovieRelease(10L, req);

        assertThat(actual.getMovieReleaseId()).isEqualTo(1L);
        assertThat(actual.getMovieDuration()).isEqualTo(140);
    }

    @Test
    @DisplayName("createMovieRelease throws IllegalArgumentException for non-positive duration")
    void createMovieReleaseInvalidDurationThrows() {
        Movie movie = Movie.builder().movieId(10L).build();
        Language lang = Language.builder().languageId(1L).build();
        Certificate cert = Certificate.builder().certificateId(2L).build();

        CreateMovieReleaseRequest req = CreateMovieReleaseRequest.builder()
                .languageId(1L)
                .certificateId(2L)
                .movieDuration(0)
                .releaseDate(LocalDate.now())
                .build();

        when(movieRepository.findById(10L)).thenReturn(Optional.of(movie));
        when(languageRepository.findById(1L)).thenReturn(Optional.of(lang));
        when(certificateRepository.findById(2L)).thenReturn(Optional.of(cert));

        assertThatThrownBy(() -> movieReleaseService.createMovieRelease(10L, req))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Movie duration must be greater than zero");
    }

    @Test
    @DisplayName("updateMovieRelease throws ConflictException when attempting to mutate movieDuration")
    void updateMovieReleaseDurationImmutabilityThrows() {
        Movie movie = Movie.builder().movieId(10L).build();
        MovieRelease release = MovieRelease.builder()
                .id(new MovieReleaseId(10L, 1L))
                .movie(movie)
                .movieDuration(120)
                .build();

        UpdateMovieReleaseRequest req = UpdateMovieReleaseRequest.builder()
                .movieDuration(150)
                .build();

        when(movieRepository.existsById(10L)).thenReturn(true);
        when(movieReleaseRepository.findByIdMovieIdAndIdMovieReleaseId(10L, 1L)).thenReturn(Optional.of(release));

        assertThatThrownBy(() -> movieReleaseService.updateMovieRelease(10L, 1L, req))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Movie duration is immutable once created");
    }

    @Test
    @DisplayName("updateMovieRelease succeeds when duration is identical")
    void updateMovieReleaseSameDurationAllowed() {
        Movie movie = Movie.builder().movieId(10L).build();
        MovieRelease release = MovieRelease.builder()
                .id(new MovieReleaseId(10L, 1L))
                .movie(movie)
                .movieDuration(120)
                .build();

        UpdateMovieReleaseRequest req = UpdateMovieReleaseRequest.builder()
                .movieDuration(120)
                .build();

        when(movieRepository.existsById(10L)).thenReturn(true);
        when(movieReleaseRepository.findByIdMovieIdAndIdMovieReleaseId(10L, 1L)).thenReturn(Optional.of(release));
        when(movieReleaseRepository.save(release)).thenReturn(release);
        when(movieReleaseMapper.toResponse(release)).thenReturn(MovieReleaseResponse.builder().movieDuration(120).build());

        MovieReleaseResponse actual = movieReleaseService.updateMovieRelease(10L, 1L, req);

        assertThat(actual.getMovieDuration()).isEqualTo(120);
        verify(movieReleaseRepository).save(release);
    }

    @Test
    @DisplayName("deleteMovieRelease translates fk_shows_movie_release DataIntegrityViolationException to MovieReleaseDependencyConflictException")
    void deleteMovieReleaseTranslatesFkShows() {
        Movie movie = Movie.builder().movieId(10L).build();
        MovieRelease release = MovieRelease.builder().id(new MovieReleaseId(10L, 1L)).movie(movie).build();

        when(movieRepository.existsById(10L)).thenReturn(true);
        when(movieReleaseRepository.findByIdMovieIdAndIdMovieReleaseId(10L, 1L)).thenReturn(Optional.of(release));

        SQLException sqlEx = new SQLException("fk_shows_movie_release", "23503");
        ConstraintViolationException cve = new ConstraintViolationException("FK error", sqlEx, "fk_shows_movie_release");
        DataIntegrityViolationException dive = new DataIntegrityViolationException("Constraint violation", cve);

        doThrow(dive).when(movieReleaseRepository).flush();

        assertThatThrownBy(() -> movieReleaseService.deleteMovieRelease(10L, 1L))
                .isInstanceOf(MovieReleaseDependencyConflictException.class)
                .hasMessageContaining("Cannot delete movie release");
    }

    @Test
    @DisplayName("createMovieRelease translates primary key constraint violation to DuplicateMovieReleaseException")
    void createMovieReleasePrimaryKeyViolationThrowsDuplicateMovieReleaseException() {
        Movie movie = Movie.builder().movieId(10L).build();
        Language lang = Language.builder().languageId(1L).languageName("English").build();
        Certificate cert = Certificate.builder().certificateId(2L).certificateSymbol("UA").build();

        CreateMovieReleaseRequest req = CreateMovieReleaseRequest.builder()
                .languageId(1L)
                .certificateId(2L)
                .movieDuration(140)
                .releaseDate(LocalDate.now())
                .build();

        when(movieRepository.findById(10L)).thenReturn(Optional.of(movie));
        when(languageRepository.findById(1L)).thenReturn(Optional.of(lang));
        when(certificateRepository.findById(2L)).thenReturn(Optional.of(cert));
        when(movieReleaseRepository.getNextReleaseId(10L)).thenReturn(1L);

        SQLException sqlEx = new SQLException("duplicate key value violates unique constraint \"movie_releases_pkey\"", "23505");
        ConstraintViolationException cve = new ConstraintViolationException("PK error", sqlEx, "movie_releases_pkey");
        DataIntegrityViolationException dive = new DataIntegrityViolationException("Constraint violation", cve);

        when(movieReleaseRepository.saveAndFlush(any(MovieRelease.class))).thenThrow(dive);

        assertThatThrownBy(() -> movieReleaseService.createMovieRelease(10L, req))
                .isInstanceOf(DuplicateMovieReleaseException.class)
                .hasMessageContaining("Movie release already exists for movie id: 10 and release id: 1");
    }

    @Test
    @DisplayName("createMovieRelease propagates original DataIntegrityViolationException when unrelated constraint is violated (exception classification)")
    void createMovieReleaseUnrelatedConstraintViolationPropagatesOriginalException() {
        Movie movie = Movie.builder().movieId(10L).build();
        Language lang = Language.builder().languageId(1L).languageName("English").build();
        Certificate cert = Certificate.builder().certificateId(2L).certificateSymbol("UA").build();

        CreateMovieReleaseRequest req = CreateMovieReleaseRequest.builder()
                .languageId(1L)
                .certificateId(2L)
                .movieDuration(140)
                .releaseDate(LocalDate.now())
                .build();

        when(movieRepository.findById(10L)).thenReturn(Optional.of(movie));
        when(languageRepository.findById(1L)).thenReturn(Optional.of(lang));
        when(certificateRepository.findById(2L)).thenReturn(Optional.of(cert));
        when(movieReleaseRepository.getNextReleaseId(10L)).thenReturn(1L);

        SQLException sqlEx = new SQLException("foreign key violation \"fk_movie_releases_language\"", "23503");
        ConstraintViolationException cve = new ConstraintViolationException("FK error", sqlEx, "fk_movie_releases_language");
        DataIntegrityViolationException dive = new DataIntegrityViolationException("Constraint violation", cve);

        when(movieReleaseRepository.saveAndFlush(any(MovieRelease.class))).thenThrow(dive);

        assertThatThrownBy(() -> movieReleaseService.createMovieRelease(10L, req))
                .isSameAs(dive)
                .isNotInstanceOf(DuplicateMovieReleaseException.class);
    }

    @Test
    @DisplayName("createMovieRelease extracts constraint name from nested SQLException message when outer constraint name is null")
    void createMovieReleaseNestedCauseSqlExceptionConstraintThrowsDuplicateMovieReleaseException() {
        Movie movie = Movie.builder().movieId(10L).build();
        Language lang = Language.builder().languageId(1L).languageName("English").build();
        Certificate cert = Certificate.builder().certificateId(2L).certificateSymbol("UA").build();

        CreateMovieReleaseRequest req = CreateMovieReleaseRequest.builder()
                .languageId(1L)
                .certificateId(2L)
                .movieDuration(140)
                .releaseDate(LocalDate.now())
                .build();

        when(movieRepository.findById(10L)).thenReturn(Optional.of(movie));
        when(languageRepository.findById(1L)).thenReturn(Optional.of(lang));
        when(certificateRepository.findById(2L)).thenReturn(Optional.of(cert));
        when(movieReleaseRepository.getNextReleaseId(10L)).thenReturn(1L);

        // Outer Hibernate ConstraintViolationException has NULL constraintName, but root SQLException has constraint in message
        SQLException sqlEx = new SQLException("ERROR: duplicate key value violates unique constraint \"movie_releases_pkey\"", "23505");
        ConstraintViolationException cve = new ConstraintViolationException("could not execute statement", sqlEx, null);
        DataIntegrityViolationException dive = new DataIntegrityViolationException("could not execute statement", cve);

        when(movieReleaseRepository.saveAndFlush(any(MovieRelease.class))).thenThrow(dive);

        assertThatThrownBy(() -> movieReleaseService.createMovieRelease(10L, req))
                .isInstanceOf(DuplicateMovieReleaseException.class)
                .hasMessageContaining("Movie release already exists for movie id: 10 and release id: 1");
    }

    @Test
    @DisplayName("reactivateMovieRelease succeeds when parent movie, language and certificate are ACTIVE")
    void reactivateMovieReleaseAllDependenciesActiveSucceeds() {
        Movie movie = Movie.builder().movieId(10L).movieStatus(MovieStatus.ACTIVE).build();
        Language lang = Language.builder().languageId(1L).languageName("English").languageStatus(LanguageStatus.ACTIVE).build();
        Certificate cert = Certificate.builder().certificateId(2L).certificateSymbol("UA").certificateStatus(CertificateStatus.ACTIVE).build();
        MovieRelease release = MovieRelease.builder()
                .id(new MovieReleaseId(10L, 1L))
                .movie(movie)
                .language(lang)
                .certificate(cert)
                .releaseStatus(MovieReleaseStatus.INACTIVE)
                .build();

        MovieRelease saved = MovieRelease.builder()
                .id(new MovieReleaseId(10L, 1L))
                .movie(movie)
                .language(lang)
                .certificate(cert)
                .releaseStatus(MovieReleaseStatus.ACTIVE)
                .build();

        when(movieRepository.findByIdForShare(10L)).thenReturn(Optional.of(movie));
        when(movieReleaseRepository.findByIdForUpdate(10L, 1L)).thenReturn(Optional.of(release));
        when(languageRepository.findById(1L)).thenReturn(Optional.of(lang));
        when(certificateRepository.findById(2L)).thenReturn(Optional.of(cert));
        when(movieReleaseRepository.save(release)).thenReturn(saved);
        when(movieReleaseMapper.toResponse(saved)).thenReturn(MovieReleaseResponse.builder()
                .movieId(10L).movieReleaseId(1L).releaseStatus(MovieReleaseStatus.ACTIVE).build());

        MovieReleaseResponse res = movieReleaseService.reactivateMovieRelease(10L, 1L, true);

        assertThat(res.getReleaseStatus()).isEqualTo(MovieReleaseStatus.ACTIVE);
        verify(movieReleaseRepository).save(release);
    }

    @Test
    @DisplayName("reactivateMovieRelease fails with ConflictException when parent movie is INACTIVE")
    void reactivateMovieReleaseParentMovieInactiveThrows() {
        Movie movie = Movie.builder().movieId(10L).movieStatus(MovieStatus.INACTIVE).build();

        when(movieRepository.findByIdForShare(10L)).thenReturn(Optional.of(movie));

        assertThatThrownBy(() -> movieReleaseService.reactivateMovieRelease(10L, 1L, true))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("parent movie is INACTIVE");
    }

    @Test
    @DisplayName("reactivateMovieRelease fails with ConflictException when associated language is INACTIVE")
    void reactivateMovieReleaseLanguageInactiveThrows() {
        Movie movie = Movie.builder().movieId(10L).movieStatus(MovieStatus.ACTIVE).build();
        Language lang = Language.builder().languageId(1L).languageName("English").languageStatus(LanguageStatus.INACTIVE).build();
        Certificate cert = Certificate.builder().certificateId(2L).certificateSymbol("UA").certificateStatus(CertificateStatus.ACTIVE).build();
        MovieRelease release = MovieRelease.builder()
                .id(new MovieReleaseId(10L, 1L))
                .movie(movie)
                .language(lang)
                .certificate(cert)
                .releaseStatus(MovieReleaseStatus.INACTIVE)
                .build();

        when(movieRepository.findByIdForShare(10L)).thenReturn(Optional.of(movie));
        when(movieReleaseRepository.findByIdForUpdate(10L, 1L)).thenReturn(Optional.of(release));
        when(languageRepository.findById(1L)).thenReturn(Optional.of(lang));

        assertThatThrownBy(() -> movieReleaseService.reactivateMovieRelease(10L, 1L, true))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("associated language is INACTIVE");
    }

    @Test
    @DisplayName("reactivateMovieRelease fails with ConflictException when associated certificate is INACTIVE")
    void reactivateMovieReleaseCertificateInactiveThrows() {
        Movie movie = Movie.builder().movieId(10L).movieStatus(MovieStatus.ACTIVE).build();
        Language lang = Language.builder().languageId(1L).languageName("English").languageStatus(LanguageStatus.ACTIVE).build();
        Certificate cert = Certificate.builder().certificateId(2L).certificateSymbol("UA").certificateStatus(CertificateStatus.INACTIVE).build();
        MovieRelease release = MovieRelease.builder()
                .id(new MovieReleaseId(10L, 1L))
                .movie(movie)
                .language(lang)
                .certificate(cert)
                .releaseStatus(MovieReleaseStatus.INACTIVE)
                .build();

        when(movieRepository.findByIdForShare(10L)).thenReturn(Optional.of(movie));
        when(movieReleaseRepository.findByIdForUpdate(10L, 1L)).thenReturn(Optional.of(release));
        when(languageRepository.findById(1L)).thenReturn(Optional.of(lang));
        when(certificateRepository.findById(2L)).thenReturn(Optional.of(cert));

        assertThatThrownBy(() -> movieReleaseService.reactivateMovieRelease(10L, 1L, true))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("associated certificate is INACTIVE");
    }

    @Test
    @DisplayName("reactivateMovieRelease fails with ConflictException when associated language is missing in database")
    void reactivateMovieReleaseMissingLanguageThrows() {
        Movie movie = Movie.builder().movieId(10L).movieStatus(MovieStatus.ACTIVE).build();
        Language lang = Language.builder().languageId(1L).build();
        Certificate cert = Certificate.builder().certificateId(2L).certificateStatus(CertificateStatus.ACTIVE).build();
        MovieRelease release = MovieRelease.builder()
                .id(new MovieReleaseId(10L, 1L))
                .movie(movie)
                .language(lang)
                .certificate(cert)
                .releaseStatus(MovieReleaseStatus.INACTIVE)
                .build();

        when(movieRepository.findByIdForShare(10L)).thenReturn(Optional.of(movie));
        when(movieReleaseRepository.findByIdForUpdate(10L, 1L)).thenReturn(Optional.of(release));
        when(languageRepository.findById(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> movieReleaseService.reactivateMovieRelease(10L, 1L, true))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("associated language is missing");
    }

    @Test
    @DisplayName("reactivateMovieRelease fails with ConflictException when associated certificate is missing in database")
    void reactivateMovieReleaseMissingCertificateThrows() {
        Movie movie = Movie.builder().movieId(10L).movieStatus(MovieStatus.ACTIVE).build();
        Language lang = Language.builder().languageId(1L).languageStatus(LanguageStatus.ACTIVE).build();
        Certificate cert = Certificate.builder().certificateId(2L).build();
        MovieRelease release = MovieRelease.builder()
                .id(new MovieReleaseId(10L, 1L))
                .movie(movie)
                .language(lang)
                .certificate(cert)
                .releaseStatus(MovieReleaseStatus.INACTIVE)
                .build();

        when(movieRepository.findByIdForShare(10L)).thenReturn(Optional.of(movie));
        when(movieReleaseRepository.findByIdForUpdate(10L, 1L)).thenReturn(Optional.of(release));
        when(languageRepository.findById(1L)).thenReturn(Optional.of(lang));
        when(certificateRepository.findById(2L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> movieReleaseService.reactivateMovieRelease(10L, 1L, true))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("associated certificate is missing");
    }

    @Test
    @DisplayName("reactivateMovieRelease is idempotent when release is already ACTIVE")
    void reactivateMovieReleaseAlreadyActiveIsIdempotent() {
        Movie movie = Movie.builder().movieId(10L).movieStatus(MovieStatus.ACTIVE).build();
        Language lang = Language.builder().languageId(1L).build();
        Certificate cert = Certificate.builder().certificateId(2L).build();
        MovieRelease release = MovieRelease.builder()
                .id(new MovieReleaseId(10L, 1L))
                .movie(movie)
                .language(lang)
                .certificate(cert)
                .releaseStatus(MovieReleaseStatus.ACTIVE)
                .build();

        when(movieRepository.findByIdForShare(10L)).thenReturn(Optional.of(movie));
        when(movieReleaseRepository.findByIdForUpdate(10L, 1L)).thenReturn(Optional.of(release));
        when(movieReleaseMapper.toResponse(release)).thenReturn(MovieReleaseResponse.builder()
                .movieId(10L).movieReleaseId(1L).releaseStatus(MovieReleaseStatus.ACTIVE).build());

        MovieReleaseResponse res = movieReleaseService.reactivateMovieRelease(10L, 1L, true);

        assertThat(res.getReleaseStatus()).isEqualTo(MovieReleaseStatus.ACTIVE);
    }

    @Test
    @DisplayName("getMovieRelease returns INACTIVE release for ADMIN")
    void getMovieReleaseInactiveForAdminSucceeds() {
        MovieRelease release = MovieRelease.builder()
                .id(new MovieReleaseId(10L, 1L))
                .releaseStatus(MovieReleaseStatus.INACTIVE)
                .build();

        when(movieRepository.existsById(10L)).thenReturn(true);
        when(movieReleaseRepository.findByIdMovieIdAndIdMovieReleaseId(10L, 1L)).thenReturn(Optional.of(release));
        when(movieReleaseMapper.toResponse(release)).thenReturn(MovieReleaseResponse.builder()
                .movieId(10L).movieReleaseId(1L).releaseStatus(MovieReleaseStatus.INACTIVE).build());

        MovieReleaseResponse res = movieReleaseService.getMovieRelease(10L, 1L, true);

        assertThat(res.getReleaseStatus()).isEqualTo(MovieReleaseStatus.INACTIVE);
    }

    @Test
    @DisplayName("getMovieRelease throws MovieReleaseNotFoundException for non-admin when release is INACTIVE")
    void getMovieReleaseInactiveForNonAdminThrowsNotFound() {
        MovieRelease release = MovieRelease.builder()
                .id(new MovieReleaseId(10L, 1L))
                .releaseStatus(MovieReleaseStatus.INACTIVE)
                .build();

        when(movieRepository.existsById(10L)).thenReturn(true);
        when(movieReleaseRepository.findByIdMovieIdAndIdMovieReleaseId(10L, 1L)).thenReturn(Optional.of(release));

        assertThatThrownBy(() -> movieReleaseService.getMovieRelease(10L, 1L, false))
                .isInstanceOf(MovieReleaseNotFoundException.class);
    }

    @Test
    @DisplayName("getReleasesForMovie filters INACTIVE releases for non-admin")
    void getReleasesForMovieFiltersInactiveForNonAdmin() {
        MovieRelease activeRel = MovieRelease.builder()
                .id(new MovieReleaseId(10L, 1L))
                .releaseStatus(MovieReleaseStatus.ACTIVE)
                .build();

        when(movieRepository.existsById(10L)).thenReturn(true);
        when(movieReleaseRepository.findByIdMovieIdAndReleaseStatus(10L, MovieReleaseStatus.ACTIVE))
                .thenReturn(List.of(activeRel));
        when(movieReleaseMapper.toResponseList(List.of(activeRel)))
                .thenReturn(List.of(MovieReleaseResponse.builder().movieId(10L).movieReleaseId(1L).releaseStatus(MovieReleaseStatus.ACTIVE).build()));

        List<MovieReleaseResponse> actual = movieReleaseService.getReleasesForMovie(10L, false);

        assertThat(actual).hasSize(1);
        assertThat(actual.get(0).getReleaseStatus()).isEqualTo(MovieReleaseStatus.ACTIVE);
    }

    @Test
    @DisplayName("getReleasesForMovie returns both ACTIVE and INACTIVE releases for ADMIN")
    void getReleasesForMovieIncludesInactiveForAdmin() {
        MovieRelease activeRel = MovieRelease.builder()
                .id(new MovieReleaseId(10L, 1L))
                .releaseStatus(MovieReleaseStatus.ACTIVE)
                .build();
        MovieRelease inactiveRel = MovieRelease.builder()
                .id(new MovieReleaseId(10L, 2L))
                .releaseStatus(MovieReleaseStatus.INACTIVE)
                .build();

        when(movieRepository.existsById(10L)).thenReturn(true);
        when(movieReleaseRepository.findByIdMovieId(10L))
                .thenReturn(List.of(activeRel, inactiveRel));
        when(movieReleaseMapper.toResponseList(List.of(activeRel, inactiveRel)))
                .thenReturn(List.of(
                        MovieReleaseResponse.builder().movieId(10L).movieReleaseId(1L).releaseStatus(MovieReleaseStatus.ACTIVE).build(),
                        MovieReleaseResponse.builder().movieId(10L).movieReleaseId(2L).releaseStatus(MovieReleaseStatus.INACTIVE).build()
                ));

        List<MovieReleaseResponse> actual = movieReleaseService.getReleasesForMovie(10L, true);

        assertThat(actual).hasSize(2);
    }
}
