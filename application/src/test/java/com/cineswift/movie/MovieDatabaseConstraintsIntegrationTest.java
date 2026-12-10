package com.cineswift.movie;

import com.cineswift.common.util.DatabaseConstraintUtils;
import com.cineswift.movie.internal.model.Certificate;
import com.cineswift.movie.internal.model.Genre;
import com.cineswift.movie.internal.model.Language;
import com.cineswift.movie.internal.model.Movie;
import com.cineswift.movie.internal.model.MovieProjection;
import com.cineswift.movie.internal.model.MovieProjectionId;
import com.cineswift.movie.internal.model.MovieRelease;
import com.cineswift.movie.internal.model.MovieReleaseId;
import com.cineswift.movie.internal.model.Projection;
import com.cineswift.movie.internal.repository.CertificateRepository;
import com.cineswift.movie.internal.repository.GenreRepository;
import com.cineswift.movie.internal.repository.LanguageRepository;
import com.cineswift.movie.internal.repository.MovieProjectionRepository;
import com.cineswift.movie.internal.repository.MovieReleaseRepository;
import com.cineswift.movie.internal.repository.MovieRepository;
import com.cineswift.movie.internal.repository.ProjectionRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import com.cineswift.test.util.TestFixtureRegistry;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class MovieDatabaseConstraintsIntegrationTest {

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private ProjectionRepository projectionRepository;

    @Autowired
    private MovieProjectionRepository movieProjectionRepository;

    @Autowired
    private MovieReleaseRepository movieReleaseRepository;

    @Autowired
    private LanguageRepository languageRepository;

    @Autowired
    private CertificateRepository certificateRepository;

    @Autowired
    private GenreRepository genreRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();
    }

    @AfterEach
    void tearDown() {
        registry.cleanUp();
    }

    @Test
    @DisplayName("Enforces uk_projections_normalized_name on duplicate projection format name")
    void projectionNameUniquenessEnforced() {
        String name = "FORMAT_" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();

        Projection p = projectionRepository.saveAndFlush(Projection.builder()
                .projectionName(name)
                .build());
        registry.registerProjection(p.getProjectionId());

        assertThatThrownBy(() -> transactionTemplate.execute(status -> {
            projectionRepository.saveAndFlush(Projection.builder()
                    .projectionName(name.toLowerCase())
                    .build());
            return null;
        })).isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(ex -> assertThat(DatabaseConstraintUtils.isConstraintViolation(
                        (DataIntegrityViolationException) ex, "uk_projections_normalized_name", "uk_projections_projection_name")).isTrue());
    }

    @Test
    @DisplayName("Enforces chk_projections_status on invalid projection status")
    void projectionStatusCheckConstraintEnforced() {
        String name = "CHK_FMT_" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO projections (projection_name, projection_status, created_at, updated_at) VALUES (?, ?, NOW(), NOW())",
                name, "INVALID_STATUS"
        )).isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(ex -> assertThat(DatabaseConstraintUtils.isConstraintViolation(
                        (DataIntegrityViolationException) ex, "chk_projections_status")).isTrue());
    }

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("Enforces movie_projection_pkey on duplicate (movie_id, projection_id) association")
    void movieProjectionPrimaryKeyEnforced() {
        Movie movie = movieRepository.saveAndFlush(Movie.builder()
                .movieTitle("Movie " + UUID.randomUUID().toString().substring(0, 6))
                .build());
        registry.registerMovie(movie.getMovieId());

        Projection projection = projectionRepository.saveAndFlush(Projection.builder()
                .projectionName("PROJ_" + UUID.randomUUID().toString().substring(0, 6).toUpperCase())
                .build());
        registry.registerProjection(projection.getProjectionId());

        jdbcTemplate.update("INSERT INTO movie_projection (movie_id, projection_id, created_at) VALUES (?, ?, ?)",
                movie.getMovieId(), projection.getProjectionId(), java.sql.Timestamp.from(java.time.Instant.now()));
        registry.registerMovieProjection(movie.getMovieId(), projection.getProjectionId());

        assertThatThrownBy(() -> transactionTemplate.execute(status -> {
            jdbcTemplate.update("INSERT INTO movie_projection (movie_id, projection_id, created_at) VALUES (?, ?, ?)",
                    movie.getMovieId(), projection.getProjectionId(), java.sql.Timestamp.from(java.time.Instant.now()));
            return null;
        })).isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(ex -> assertThat(DatabaseConstraintUtils.isConstraintViolation(
                        (DataIntegrityViolationException) ex, "movie_projection_pkey")).isTrue());
    }

    @Test
    @DisplayName("Enforces fk_movie_projection_projection on invalid projection_id")
    void movieProjectionForeignKeyEnforced() {
        Movie movie = movieRepository.saveAndFlush(Movie.builder()
                .movieTitle("Movie " + UUID.randomUUID().toString().substring(0, 6))
                .build());
        registry.registerMovie(movie.getMovieId());

        Projection dummyProjection = Projection.builder().projectionId(-999L).build();

        assertThatThrownBy(() -> transactionTemplate.execute(status -> {
            movieProjectionRepository.saveAndFlush(MovieProjection.builder()
                    .id(new MovieProjectionId(movie.getMovieId(), -999L))
                    .movie(movie)
                    .projection(dummyProjection)
                    .build());
            return null;
        })).isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(ex -> assertThat(DatabaseConstraintUtils.isConstraintViolation(
                        (DataIntegrityViolationException) ex, "fk_movie_projection_projection")).isTrue());
    }

    @Test
    @DisplayName("Enforces fk_movie_releases_movie on invalid movie_id")
    void movieReleaseForeignKeyEnforced() {
        Language lang = languageRepository.saveAndFlush(Language.builder()
                .languageName("Lang " + UUID.randomUUID().toString().substring(0, 6))
                .build());
        registry.registerLanguage(lang.getLanguageId());

        Certificate cert = certificateRepository.saveAndFlush(Certificate.builder()
                .certificateSymbol("C" + UUID.randomUUID().toString().substring(0, 4))
                .build());
        registry.registerCertificate(cert.getCertificateId());

        Movie dummyMovie = Movie.builder().movieId(-999L).build();

        assertThatThrownBy(() -> transactionTemplate.execute(status -> {
            movieReleaseRepository.saveAndFlush(MovieRelease.builder()
                    .id(new MovieReleaseId(-999L, 1L))
                    .movie(dummyMovie)
                    .language(lang)
                    .certificate(cert)
                    .movieDuration(120)
                    .releaseDate(LocalDate.now())
                    .build());
            return null;
        })).isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(ex -> assertThat(DatabaseConstraintUtils.isConstraintViolation(
                        (DataIntegrityViolationException) ex, "fk_movie_releases_movie")).isTrue());
    }

    @Test
    @DisplayName("Enforces uk_genres_normalized_name on duplicate normalized genre name")
    void genreNormalizedNameUniquenessEnforced() {
        String baseName = "GenreNorm_" + UUID.randomUUID().toString().substring(0, 6);

        Genre g = genreRepository.saveAndFlush(Genre.builder()
                .genreName(baseName)
                .build());
        registry.registerGenre(g.getGenreId());

        assertThatThrownBy(() -> transactionTemplate.execute(status -> {
            genreRepository.saveAndFlush(Genre.builder()
                    .genreName("  " + baseName.toLowerCase() + "  ")
                    .build());
            return null;
        })).isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(ex -> assertThat(DatabaseConstraintUtils.isConstraintViolation(
                        (DataIntegrityViolationException) ex, "uk_genres_normalized_name")).isTrue());
    }

    @Test
    @DisplayName("Enforces uk_languages_normalized_name on duplicate normalized language name")
    void languageNormalizedNameUniquenessEnforced() {
        String baseName = "LangNorm_" + UUID.randomUUID().toString().substring(0, 6);

        Language l = languageRepository.saveAndFlush(Language.builder()
                .languageName(baseName)
                .build());
        registry.registerLanguage(l.getLanguageId());

        assertThatThrownBy(() -> transactionTemplate.execute(status -> {
            languageRepository.saveAndFlush(Language.builder()
                    .languageName("  " + baseName.toLowerCase() + "  ")
                    .build());
            return null;
        })).isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(ex -> assertThat(DatabaseConstraintUtils.isConstraintViolation(
                        (DataIntegrityViolationException) ex, "uk_languages_normalized_name", "language_name", "uk7frcoader3e973dr2c7x3i3k8")).isTrue());
    }

    @Test
    @DisplayName("Enforces uk_certificates_normalized_symbol on duplicate normalized certificate symbol")
    void certificateNormalizedSymbolUniquenessEnforced() {
        String baseSymbol = "CertNorm_" + UUID.randomUUID().toString().substring(0, 6);

        Certificate c = certificateRepository.saveAndFlush(Certificate.builder()
                .certificateSymbol(baseSymbol)
                .build());
        registry.registerCertificate(c.getCertificateId());

        assertThatThrownBy(() -> transactionTemplate.execute(status -> {
            certificateRepository.saveAndFlush(Certificate.builder()
                    .certificateSymbol("  " + baseSymbol.toLowerCase() + "  ")
                    .build());
            return null;
        })).isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(ex -> assertThat(DatabaseConstraintUtils.isConstraintViolation(
                        (DataIntegrityViolationException) ex, "uk_certificates_normalized_symbol", "certificate_symbol", "ukp0ca4acse5pq7hyyff5s34p1b")).isTrue());
    }
}
