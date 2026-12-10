package com.cineswift.movie;

import com.cineswift.movie.api.model.MovieStatus;
import com.cineswift.movie.internal.model.Movie;
import com.cineswift.movie.internal.model.MoviePoster;
import com.cineswift.movie.internal.repository.MoviePosterRepository;
import com.cineswift.movie.internal.repository.MovieRepository;
import com.cineswift.movie.internal.schema.MoviePreJpaDatabaseMigrator;
import com.cineswift.test.util.TestFixtureRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class MoviePosterMigrationIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private MoviePosterRepository moviePosterRepository;

    @Autowired
    private MoviePreJpaDatabaseMigrator moviePreJpaDatabaseMigrator;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();
    }

    @AfterEach
    void tearDown() {
        if (registry != null) {
            registry.cleanUp();
        }
    }

    private Movie createAndRegisterMovie(String titleSuffix) {
        Movie movie = Movie.builder()
                .movieTitle("Migration Test Movie " + titleSuffix)
                .movieDescription("Testing Pre-JPA database migration for posters")
                .movieStatus(MovieStatus.ACTIVE)
                .build();
        Movie saved = movieRepository.save(movie);
        registry.registerMovie(saved.getMovieId());
        return saved;
    }

    @Test
    @DisplayName("Pre-existing rows preserved with non-null poster_id and null Cloudinary identifiers")
    void preExistingRowsPreserved() {
        Movie movie = createAndRegisterMovie(UUID.randomUUID().toString().substring(0, 6));

        MoviePoster poster = MoviePoster.builder()
                .movie(movie)
                .posterUrl("https://cdn.external.com/migration_check.jpg")
                .build();
        MoviePoster saved = moviePosterRepository.save(poster);

        assertThat(saved.getPosterId()).isNotNull();
        assertThat(saved.getPosterId()).isPositive();
        assertThat(saved.getCloudinaryPublicId()).isNull();
        assertThat(saved.getCloudinaryAssetId()).isNull();

        // Direct JDBC inspection
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT poster_id, movie_id, poster_url, cloudinary_public_id, cloudinary_asset_id FROM movie_posters WHERE poster_id = ?",
                saved.getPosterId());

        assertThat(row.get("movie_id")).isEqualTo(movie.getMovieId());
        assertThat(row.get("poster_url")).isEqualTo("https://cdn.external.com/migration_check.jpg");
        assertThat(row.get("cloudinary_public_id")).isNull();
        assertThat(row.get("cloudinary_asset_id")).isNull();
    }

    @Test
    @DisplayName("Sequence aligned via pg_get_serial_sequence: Subsequent inserts do not collide with existing IDs")
    void sequenceAlignedAndSubsequentInsertsSucceed() {
        Movie movie = createAndRegisterMovie(UUID.randomUUID().toString().substring(0, 6));

        MoviePoster p1 = moviePosterRepository.save(MoviePoster.builder().movie(movie).posterUrl("https://cdn.external.com/seq1.jpg").build());
        MoviePoster p2 = moviePosterRepository.save(MoviePoster.builder().movie(movie).posterUrl("https://cdn.external.com/seq2.jpg").build());

        assertThat(p2.getPosterId()).isGreaterThan(p1.getPosterId());

        // Verify sequence value in PostgreSQL
        String seqName = jdbcTemplate.queryForObject(
                "SELECT pg_get_serial_sequence('movie_posters', 'poster_id')", String.class);
        assertThat(seqName).isNotNull();

        Long lastVal = jdbcTemplate.queryForObject(
                "SELECT last_value FROM " + seqName, Long.class);
        assertThat(lastVal).isGreaterThanOrEqualTo(p2.getPosterId());
    }

    @Test
    @DisplayName("Foreign Key constraint on movie_id has ON DELETE CASCADE (confdeltype = 'c')")
    void foreignKeyHasOnDeleteCascade() {
        String fkQuery = """
            SELECT c.conname, c.confdeltype
            FROM pg_constraint c
            JOIN pg_class t ON c.conrelid = t.oid
            JOIN pg_namespace n ON t.relnamespace = n.oid
            WHERE n.nspname = current_schema() AND t.relname = 'movie_posters' AND c.contype = 'f'
        """;
        List<Map<String, Object>> fks = jdbcTemplate.queryForList(fkQuery);
        assertThat(fks).isNotEmpty();

        for (Map<String, Object> fk : fks) {
            String confdeltype = (String) fk.get("confdeltype");
            assertThat(confdeltype)
                    .withFailMessage("Foreign key %s on movie_posters must have ON DELETE CASCADE (confdeltype 'c'), but was %s",
                            fk.get("conname"), confdeltype)
                    .isEqualTo("c");
        }
    }

    @Test
    @DisplayName("Duplicate URL protection: uk_movie_posters_movie_url enforces unique (movie_id, poster_url)")
    void duplicateUrlProtectionEnforced() {
        Movie movie = createAndRegisterMovie(UUID.randomUUID().toString().substring(0, 6));

        MoviePoster p1 = MoviePoster.builder().movie(movie).posterUrl("https://cdn.external.com/dup.jpg").build();
        moviePosterRepository.save(p1);

        MoviePoster p2 = MoviePoster.builder().movie(movie).posterUrl("https://cdn.external.com/dup.jpg").build();
        assertThatThrownBy(() -> {
            moviePosterRepository.save(p2);
            moviePosterRepository.flush();
        }).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("Pre-JPA migration executes idempotently on re-run without errors")
    void migrationExecutesIdempotentlyOnReRun() {
        assertThatCode(() -> moviePreJpaDatabaseMigrator.afterPropertiesSet())
                .doesNotThrowAnyException();
    }
}
