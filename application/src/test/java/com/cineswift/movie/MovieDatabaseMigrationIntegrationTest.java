package com.cineswift.movie;

import com.cineswift.movie.internal.schema.MovieDatabaseInitializer;
import com.cineswift.movie.internal.schema.MoviePreJpaDatabaseMigrator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import com.cineswift.test.util.TestFixtureRegistry;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestExecutionListeners;
import com.cineswift.test.util.IsolatedSchemaSupport;

import java.util.UUID;

@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestExecutionListeners(
        listeners = {IsolatedSchemaSupport.CleanupListener.class},
        mergeMode = TestExecutionListeners.MergeMode.MERGE_WITH_DEFAULTS
)
class MovieDatabaseMigrationIntegrationTest {

    public static final String ISOLATED_SCHEMA = "movie_mig_" + UUID.randomUUID().toString().replace("-", "");

    @DynamicPropertySource
    static void configureIsolatedSchema(DynamicPropertyRegistry propertyRegistry) {
        IsolatedSchemaSupport.provisionSchema(ISOLATED_SCHEMA, List.of(
                "movies",
                "movie_releases",
                "shows",
                "genres",
                "languages",
                "certificates",
                "projections"
        ));
        propertyRegistry.add("spring.datasource.url", () -> "jdbc:postgresql://localhost:5432/cineswift_test?currentSchema=" + ISOLATED_SCHEMA + ",public");
    }

    @Autowired
    private MoviePreJpaDatabaseMigrator migrator;

    @Autowired
    private MovieDatabaseInitializer initializer;

    @Autowired
    private JdbcTemplate jdbcTemplate;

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
    @DisplayName("Idempotent pre-JPA migration and post-JPA initializer establish status defaults, NOT NULL, and check constraints")
    void testMigrationAndInitializerEstablishSchemaConstraints() throws Exception {
        migrator.afterPropertiesSet();
        initializer.run(new DefaultApplicationArguments());

        // Verify movies.movie_status
        Map<String, Object> movieColMeta = jdbcTemplate.queryForMap("""
                SELECT column_name, data_type, is_nullable, column_default
                FROM information_schema.columns
                WHERE table_schema = current_schema() AND table_name = 'movies' AND column_name = 'movie_status'
                """);
        assertThat(movieColMeta.get("column_name")).isEqualTo("movie_status");
        assertThat(movieColMeta.get("is_nullable")).isEqualTo("NO");
        assertThat((String) movieColMeta.get("column_default")).contains("ACTIVE");

        // Verify movie_releases.release_status
        Map<String, Object> releaseColMeta = jdbcTemplate.queryForMap("""
                SELECT column_name, data_type, is_nullable, column_default
                FROM information_schema.columns
                WHERE table_schema = current_schema() AND table_name = 'movie_releases' AND column_name = 'release_status'
                """);
        assertThat(releaseColMeta.get("column_name")).isEqualTo("release_status");
        assertThat(releaseColMeta.get("is_nullable")).isEqualTo("NO");
        assertThat((String) releaseColMeta.get("column_default")).contains("ACTIVE");

        // Verify check constraint on movies
        Map<String, Object> movieCheck = jdbcTemplate.queryForMap("""
                SELECT c.conname, c.convalidated, pg_get_constraintdef(c.oid) AS def
                FROM pg_constraint c
                JOIN pg_class t ON c.conrelid = t.oid
                JOIN pg_namespace n ON t.relnamespace = n.oid
                WHERE n.nspname = current_schema() AND t.relname = 'movies' AND c.conname = 'chk_movies_status'
                """);
        assertThat((Boolean) movieCheck.get("convalidated")).isTrue();
        assertThat(((String) movieCheck.get("def")).toUpperCase()).contains("ACTIVE", "INACTIVE");

        // Verify check constraint on movie_releases
        Map<String, Object> releaseCheck = jdbcTemplate.queryForMap("""
                SELECT c.conname, c.convalidated, pg_get_constraintdef(c.oid) AS def
                FROM pg_constraint c
                JOIN pg_class t ON c.conrelid = t.oid
                JOIN pg_namespace n ON t.relnamespace = n.oid
                WHERE n.nspname = current_schema() AND t.relname = 'movie_releases' AND c.conname = 'chk_movie_releases_status'
                """);
        assertThat((Boolean) releaseCheck.get("convalidated")).isTrue();
        assertThat(((String) releaseCheck.get("def")).toUpperCase()).contains("ACTIVE", "INACTIVE");

        // Verify indexes exist and target correct columns
        Map<String, Object> idxShowsMovie = jdbcTemplate.queryForMap("""
                SELECT indexname, indexdef FROM pg_indexes
                WHERE schemaname = current_schema() AND tablename = 'shows' AND indexname = 'idx_shows_movie_status'
                """);
        assertThat(((String) idxShowsMovie.get("indexdef")).toLowerCase()).contains("movie_id", "show_status");

        Map<String, Object> idxShowsRelease = jdbcTemplate.queryForMap("""
                SELECT indexname, indexdef FROM pg_indexes
                WHERE schemaname = current_schema() AND tablename = 'shows' AND indexname = 'idx_shows_movie_release_status'
                """);
        assertThat(((String) idxShowsRelease.get("indexdef")).toLowerCase()).contains("movie_id", "movie_release_id", "show_status");

        Map<String, Object> idxMovies = jdbcTemplate.queryForMap("""
                SELECT indexname, indexdef FROM pg_indexes
                WHERE schemaname = current_schema() AND tablename = 'movies' AND indexname = 'idx_movies_status_title_id'
                """);
        assertThat(((String) idxMovies.get("indexdef")).toLowerCase()).contains("movie_status", "movie_title", "movie_id");

        Map<String, Object> idxReleases = jdbcTemplate.queryForMap("""
                SELECT indexname, indexdef FROM pg_indexes
                WHERE schemaname = current_schema() AND tablename = 'movie_releases' AND indexname = 'idx_movie_releases_movie_status'
                """);
        assertThat(((String) idxReleases.get("indexdef")).toLowerCase()).contains("movie_id", "release_status");

        // Verify genres.genre_status
        Map<String, Object> genreColMeta = jdbcTemplate.queryForMap("""
                SELECT column_name, data_type, character_maximum_length, is_nullable, column_default
                FROM information_schema.columns
                WHERE table_schema = current_schema() AND table_name = 'genres' AND column_name = 'genre_status'
                """);
        assertThat(genreColMeta.get("column_name")).isEqualTo("genre_status");
        assertThat(genreColMeta.get("is_nullable")).isEqualTo("NO");
        assertThat((String) genreColMeta.get("column_default")).contains("ACTIVE");
        assertThat(((Number) genreColMeta.get("character_maximum_length")).intValue()).isEqualTo(20);

        // Verify check constraint on genres
        Map<String, Object> genreCheck = jdbcTemplate.queryForMap("""
                SELECT c.conname, c.convalidated, pg_get_constraintdef(c.oid) AS def
                FROM pg_constraint c
                JOIN pg_class t ON c.conrelid = t.oid
                JOIN pg_namespace n ON t.relnamespace = n.oid
                WHERE n.nspname = current_schema() AND t.relname = 'genres' AND c.conname = 'chk_genres_status'
                """);
        assertThat((Boolean) genreCheck.get("convalidated")).isTrue();
        assertThat(((String) genreCheck.get("def")).toUpperCase()).contains("ACTIVE", "INACTIVE");

        // Verify unique normalized index on genres
        Map<String, Object> genreIdx = jdbcTemplate.queryForMap("""
                SELECT i.indisunique, pg_get_indexdef(i.indexrelid) AS indexdef, pg_get_expr(i.indexprs, i.indrelid) AS expr
                FROM pg_index i
                JOIN pg_class c ON c.oid = i.indexrelid
                JOIN pg_class t ON t.oid = i.indrelid
                JOIN pg_namespace n ON n.oid = t.relnamespace
                WHERE n.nspname = current_schema() AND t.relname = 'genres' AND c.relname = 'uk_genres_normalized_name'
                """);
        assertThat((Boolean) genreIdx.get("indisunique")).isTrue();
        String genreIdxDef = ((String) genreIdx.get("indexdef")).toLowerCase();
        assertThat(genreIdxDef).contains("lower", "genre_name");
        assertThat(genreIdxDef.contains("btrim") || genreIdxDef.contains("trim")).isTrue();

        // Verify languages.language_status
        Map<String, Object> langColMeta = jdbcTemplate.queryForMap("""
                SELECT column_name, data_type, character_maximum_length, is_nullable, column_default
                FROM information_schema.columns
                WHERE table_schema = current_schema() AND table_name = 'languages' AND column_name = 'language_status'
                """);
        assertThat(langColMeta.get("column_name")).isEqualTo("language_status");
        assertThat(langColMeta.get("is_nullable")).isEqualTo("NO");
        assertThat((String) langColMeta.get("column_default")).contains("ACTIVE");
        assertThat(((Number) langColMeta.get("character_maximum_length")).intValue()).isEqualTo(20);

        // Verify check constraint on languages
        Map<String, Object> langCheck = jdbcTemplate.queryForMap("""
                SELECT c.conname, c.convalidated, pg_get_constraintdef(c.oid) AS def
                FROM pg_constraint c
                JOIN pg_class t ON c.conrelid = t.oid
                JOIN pg_namespace n ON t.relnamespace = n.oid
                WHERE n.nspname = current_schema() AND t.relname = 'languages' AND c.conname = 'chk_languages_status'
                """);
        assertThat((Boolean) langCheck.get("convalidated")).isTrue();
        assertThat(((String) langCheck.get("def")).toUpperCase()).contains("ACTIVE", "INACTIVE");

        // Verify unique normalized index on languages
        Map<String, Object> langIdx = jdbcTemplate.queryForMap("""
                SELECT i.indisunique,
                       i.indnatts,
                       i.indnkeyatts,
                       pg_get_expr(i.indpred, i.indrelid) AS predicate,
                       pg_get_indexdef(i.indexrelid) AS indexdef,
                       pg_get_expr(i.indexprs, i.indrelid) AS expr
                FROM pg_index i
                JOIN pg_class c ON c.oid = i.indexrelid
                JOIN pg_class t ON t.oid = i.indrelid
                JOIN pg_namespace n ON n.oid = t.relnamespace
                WHERE n.nspname = current_schema() AND t.relname = 'languages' AND c.relname = 'uk_languages_normalized_name'
                """);
        assertThat((Boolean) langIdx.get("indisunique")).isTrue();
        assertThat(((Number) langIdx.get("indnatts")).intValue()).isEqualTo(1);
        assertThat(((Number) langIdx.get("indnkeyatts")).intValue()).isEqualTo(1);
        assertThat(langIdx.get("predicate")).isNull();
        String langIdxDef = ((String) langIdx.get("indexdef")).toLowerCase();
        assertThat(langIdxDef).contains("lower", "language_name");
        assertThat(langIdxDef.contains("btrim") || langIdxDef.contains("trim")).isTrue();

        // Verify redundant raw unique constraint on languages has been dropped
        List<Map<String, Object>> rawConstraints = jdbcTemplate.queryForList("""
                SELECT c.conname, pg_get_constraintdef(c.oid) AS def
                FROM pg_constraint c
                JOIN pg_class t ON c.conrelid = t.oid
                JOIN pg_namespace n ON t.relnamespace = n.oid
                WHERE n.nspname = current_schema() AND t.relname = 'languages' AND c.contype = 'u'
                """);
        boolean hasRawConstraint = rawConstraints.stream()
                .anyMatch(con -> "UNIQUE (language_name)".equalsIgnoreCase((String) con.get("def")));
        assertThat(hasRawConstraint).isFalse();

        // Verify certificates.certificate_status
        Map<String, Object> certStatusColMeta = jdbcTemplate.queryForMap("""
                SELECT column_name, data_type, character_maximum_length, is_nullable, column_default
                FROM information_schema.columns
                WHERE table_schema = current_schema() AND table_name = 'certificates' AND column_name = 'certificate_status'
                """);
        assertThat(certStatusColMeta.get("column_name")).isEqualTo("certificate_status");
        assertThat(certStatusColMeta.get("is_nullable")).isEqualTo("NO");
        assertThat((String) certStatusColMeta.get("column_default")).contains("ACTIVE");
        assertThat(((Number) certStatusColMeta.get("character_maximum_length")).intValue()).isEqualTo(20);

        // Verify certificates.certificate_symbol VARCHAR(50) NOT NULL
        Map<String, Object> certSymbolColMeta = jdbcTemplate.queryForMap("""
                SELECT column_name, data_type, character_maximum_length, is_nullable
                FROM information_schema.columns
                WHERE table_schema = current_schema() AND table_name = 'certificates' AND column_name = 'certificate_symbol'
                """);
        assertThat(certSymbolColMeta.get("column_name")).isEqualTo("certificate_symbol");
        assertThat(certSymbolColMeta.get("is_nullable")).isEqualTo("NO");
        assertThat(((Number) certSymbolColMeta.get("character_maximum_length")).intValue()).isEqualTo(50);

        // Verify check constraint on certificates
        Map<String, Object> certCheck = jdbcTemplate.queryForMap("""
                SELECT c.conname, c.convalidated, pg_get_constraintdef(c.oid) AS def
                FROM pg_constraint c
                JOIN pg_class t ON c.conrelid = t.oid
                JOIN pg_namespace n ON t.relnamespace = n.oid
                WHERE n.nspname = current_schema() AND t.relname = 'certificates' AND c.conname = 'chk_certificates_status'
                """);
        assertThat((Boolean) certCheck.get("convalidated")).isTrue();
        assertThat(((String) certCheck.get("def")).toUpperCase()).contains("ACTIVE", "INACTIVE");

        // Verify unique normalized index on certificates
        Map<String, Object> certIdx = jdbcTemplate.queryForMap("""
                SELECT i.indisunique,
                       i.indnatts,
                       i.indnkeyatts,
                       pg_get_expr(i.indpred, i.indrelid) AS predicate,
                       pg_get_indexdef(i.indexrelid) AS indexdef,
                       pg_get_expr(i.indexprs, i.indrelid) AS expr
                FROM pg_index i
                JOIN pg_class c ON c.oid = i.indexrelid
                JOIN pg_class t ON t.oid = i.indrelid
                JOIN pg_namespace n ON n.oid = t.relnamespace
                WHERE n.nspname = current_schema() AND t.relname = 'certificates' AND c.relname = 'uk_certificates_normalized_symbol'
                """);
        assertThat((Boolean) certIdx.get("indisunique")).isTrue();
        assertThat(((Number) certIdx.get("indnatts")).intValue()).isEqualTo(1);
        assertThat(((Number) certIdx.get("indnkeyatts")).intValue()).isEqualTo(1);
        assertThat(certIdx.get("predicate")).isNull();
        String certIdxDef = ((String) certIdx.get("indexdef")).toLowerCase();
        assertThat(certIdxDef).contains("lower", "certificate_symbol");
        assertThat(certIdxDef.contains("btrim") || certIdxDef.contains("trim")).isTrue();

        // Verify redundant raw unique constraint on certificates has been dropped
        List<Map<String, Object>> certRawConstraints = jdbcTemplate.queryForList("""
                SELECT c.conname, pg_get_constraintdef(c.oid) AS def
                FROM pg_constraint c
                JOIN pg_class t ON c.conrelid = t.oid
                JOIN pg_namespace n ON t.relnamespace = n.oid
                WHERE n.nspname = current_schema() AND t.relname = 'certificates' AND c.contype = 'u'
                """);
        boolean hasCertRawConstraint = certRawConstraints.stream()
                .anyMatch(con -> "UNIQUE (certificate_symbol)".equalsIgnoreCase((String) con.get("def")));
        assertThat(hasCertRawConstraint).isFalse();

        // Verify projections.projection_status
        Map<String, Object> projStatusColMeta = jdbcTemplate.queryForMap("""
                SELECT column_name, data_type, character_maximum_length, is_nullable, column_default
                FROM information_schema.columns
                WHERE table_schema = current_schema() AND table_name = 'projections' AND column_name = 'projection_status'
                """);
        assertThat(projStatusColMeta.get("column_name")).isEqualTo("projection_status");
        assertThat(projStatusColMeta.get("is_nullable")).isEqualTo("NO");
        assertThat((String) projStatusColMeta.get("column_default")).contains("ACTIVE");
        assertThat(((Number) projStatusColMeta.get("character_maximum_length")).intValue()).isEqualTo(20);

        // Verify projections.projection_name VARCHAR(100) NOT NULL
        Map<String, Object> projNameColMeta = jdbcTemplate.queryForMap("""
                SELECT column_name, data_type, character_maximum_length, is_nullable
                FROM information_schema.columns
                WHERE table_schema = current_schema() AND table_name = 'projections' AND column_name = 'projection_name'
                """);
        assertThat(projNameColMeta.get("column_name")).isEqualTo("projection_name");
        assertThat(projNameColMeta.get("is_nullable")).isEqualTo("NO");
        assertThat(((Number) projNameColMeta.get("character_maximum_length")).intValue()).isEqualTo(100);

        // Verify check constraint on projections
        Map<String, Object> projCheck = jdbcTemplate.queryForMap("""
                SELECT c.conname, c.convalidated, pg_get_constraintdef(c.oid) AS def
                FROM pg_constraint c
                JOIN pg_class t ON c.conrelid = t.oid
                JOIN pg_namespace n ON t.relnamespace = n.oid
                WHERE n.nspname = current_schema() AND t.relname = 'projections' AND c.conname = 'chk_projections_status'
                """);
        assertThat((Boolean) projCheck.get("convalidated")).isTrue();
        assertThat(((String) projCheck.get("def")).toUpperCase()).contains("ACTIVE", "INACTIVE");

        // Verify unique normalized index on projections
        Map<String, Object> projIdx = jdbcTemplate.queryForMap("""
                SELECT i.indisunique,
                       i.indnatts,
                       i.indnkeyatts,
                       pg_get_expr(i.indpred, i.indrelid) AS predicate,
                       pg_get_indexdef(i.indexrelid) AS indexdef,
                       pg_get_expr(i.indexprs, i.indrelid) AS expr
                FROM pg_index i
                JOIN pg_class c ON c.oid = i.indexrelid
                JOIN pg_class t ON t.oid = i.indrelid
                JOIN pg_namespace n ON n.oid = t.relnamespace
                WHERE n.nspname = current_schema() AND t.relname = 'projections' AND c.relname = 'uk_projections_normalized_name'
                """);
        assertThat((Boolean) projIdx.get("indisunique")).isTrue();
        assertThat(((Number) projIdx.get("indnatts")).intValue()).isEqualTo(1);
        assertThat(((Number) projIdx.get("indnkeyatts")).intValue()).isEqualTo(1);
        assertThat(projIdx.get("predicate")).isNull();
        String projIdxDef = ((String) projIdx.get("indexdef")).toLowerCase();
        assertThat(projIdxDef).contains("lower", "projection_name");
        assertThat(projIdxDef.contains("btrim") || projIdxDef.contains("trim")).isTrue();

        // Verify redundant raw unique constraint on projections has been dropped
        List<Map<String, Object>> projRawConstraints = jdbcTemplate.queryForList("""
                SELECT c.conname, pg_get_constraintdef(c.oid) AS def
                FROM pg_constraint c
                JOIN pg_class t ON c.conrelid = t.oid
                JOIN pg_namespace n ON t.relnamespace = n.oid
                WHERE n.nspname = current_schema() AND t.relname = 'projections' AND c.contype = 'u'
                """);
        boolean hasProjRawConstraint = projRawConstraints.stream()
                .anyMatch(con -> "UNIQUE (projection_name)".equalsIgnoreCase((String) con.get("def")));
        assertThat(hasProjRawConstraint).isFalse();
    }

    @Test
    @DisplayName("Detects and safely repairs an incorrectly defined index in PostgreSQL catalog")
    void testStaleIndexDetectionAndReplacement() {
        // Intentionally create a stale index with wrong columns
        jdbcTemplate.execute("DROP INDEX IF EXISTS idx_movies_status_title_id");
        jdbcTemplate.execute("CREATE INDEX idx_movies_status_title_id ON movies (movie_title)");

        // Verify the stale definition is currently in place
        Map<String, Object> staleMeta = jdbcTemplate.queryForMap("""
                SELECT indexdef FROM pg_indexes
                WHERE schemaname = current_schema() AND tablename = 'movies' AND indexname = 'idx_movies_status_title_id'
                """);
        assertThat(((String) staleMeta.get("indexdef")).toLowerCase()).doesNotContain("movie_status");

        // Initializer must detect the mismatch, drop it, and recreate the correct definition
        initializer.run(new DefaultApplicationArguments());

        Map<String, Object> repairedMeta = jdbcTemplate.queryForMap("""
                SELECT indexdef FROM pg_indexes
                WHERE schemaname = current_schema() AND tablename = 'movies' AND indexname = 'idx_movies_status_title_id'
                """);
        String def = ((String) repairedMeta.get("indexdef")).toLowerCase();
        assertThat(def).contains("movie_status", "movie_title", "movie_id");
    }

    @Test
    @DisplayName("Check constraint rejects invalid status insertions")
    void testCheckConstraintRejection() {
        assertThatThrownBy(() -> {
            jdbcTemplate.execute("INSERT INTO movies (movie_title, movie_status, created_at, updated_at) " +
                    "VALUES ('Test Check', 'INVALID_STATUS', NOW(), NOW())");
        }).satisfies(ex -> assertThat(ex.getMessage()).containsAnyOf("chk_movies_status", "movies_movie_status_check"));
    }

    @Test
    @DisplayName("Genre check constraint rejects invalid status insertions")
    void testGenreCheckConstraintRejection() {
        assertThatThrownBy(() -> {
            jdbcTemplate.execute("INSERT INTO genres (genre_name, genre_status) " +
                    "VALUES ('Test Genre Check', 'INVALID_STATUS')");
        }).satisfies(ex -> assertThat(ex.getMessage()).containsAnyOf("chk_genres_status", "genres_genre_status_check"));
    }

    @Test
    @DisplayName("Unique normalized index uk_genres_normalized_name rejects case and whitespace variants")
    void testGenreNormalizedIndexRejection() {
        String baseName = "NormGen_" + java.util.UUID.randomUUID().toString().substring(0, 6);
        jdbcTemplate.execute("INSERT INTO genres (genre_name, genre_status) VALUES ('" + baseName + "', 'ACTIVE')");
        Long id = jdbcTemplate.queryForObject("SELECT genre_id FROM genres WHERE genre_name = ?", Long.class, baseName);
        registry.registerGenre(id);

        assertThatThrownBy(() -> {
            jdbcTemplate.execute("INSERT INTO genres (genre_name, genre_status) VALUES ('  " + baseName.toLowerCase() + "  ', 'ACTIVE')");
        }).satisfies(ex -> assertThat(ex.getMessage()).containsAnyOf("uk_genres_normalized_name", "genres_lower_idx"));
    }

    @Test
    @DisplayName("Language check constraint rejects invalid status insertions")
    void testLanguageCheckConstraintRejection() {
        assertThatThrownBy(() -> {
            jdbcTemplate.execute("INSERT INTO languages (language_name, language_status) " +
                    "VALUES ('Test Language Check', 'INVALID_STATUS')");
        }).satisfies(ex -> assertThat(ex.getMessage()).containsAnyOf("chk_languages_status", "languages_language_status_check"));
    }

    @Test
    @DisplayName("Unique normalized index uk_languages_normalized_name rejects case and whitespace variants")
    void testLanguageNormalizedIndexRejection() {
        String baseName = "NormLang_" + java.util.UUID.randomUUID().toString().substring(0, 6);
        jdbcTemplate.execute("INSERT INTO languages (language_name, language_status) VALUES ('" + baseName + "', 'ACTIVE')");
        Long id = jdbcTemplate.queryForObject("SELECT language_id FROM languages WHERE language_name = ?", Long.class, baseName);
        registry.registerLanguage(id);

        assertThatThrownBy(() -> {
            jdbcTemplate.execute("INSERT INTO languages (language_name, language_status) VALUES ('  " + baseName.toLowerCase() + "  ', 'ACTIVE')");
        }).satisfies(ex -> assertThat(ex.getMessage()).containsAnyOf("uk_languages_normalized_name", "languages_lower_idx"));
    }

    @Test
    @DisplayName("Certificate check constraint rejects invalid status insertions")
    void testCertificateCheckConstraintRejection() {
        assertThatThrownBy(() -> {
            jdbcTemplate.execute("INSERT INTO certificates (certificate_symbol, certificate_status) " +
                    "VALUES ('Test Cert Check', 'INVALID_STATUS')");
        }).satisfies(ex -> assertThat(ex.getMessage()).containsAnyOf("chk_certificates_status", "certificates_certificate_status_check"));
    }

    @Test
    @DisplayName("Unique normalized index uk_certificates_normalized_symbol rejects case and whitespace variants")
    void testCertificateNormalizedIndexRejection() {
        String baseSymbol = "NormCert_" + java.util.UUID.randomUUID().toString().substring(0, 6);
        jdbcTemplate.execute("INSERT INTO certificates (certificate_symbol, certificate_status) VALUES ('" + baseSymbol + "', 'ACTIVE')");
        Long id = jdbcTemplate.queryForObject("SELECT certificate_id FROM certificates WHERE certificate_symbol = ?", Long.class, baseSymbol);
        registry.registerCertificate(id);

        assertThatThrownBy(() -> {
            jdbcTemplate.execute("INSERT INTO certificates (certificate_symbol, certificate_status) VALUES ('  " + baseSymbol.toLowerCase() + "  ', 'ACTIVE')");
        }).satisfies(ex -> assertThat(ex.getMessage()).containsAnyOf("uk_certificates_normalized_symbol", "certificates_lower_idx"));
    }

    @Test
    @DisplayName("Projection check constraint rejects invalid status insertions")
    void testProjectionCheckConstraintRejection() {
        assertThatThrownBy(() -> {
            jdbcTemplate.execute("INSERT INTO projections (projection_name, projection_status, created_at, updated_at) " +
                    "VALUES ('Test Proj Check', 'INVALID_STATUS', NOW(), NOW())");
        }).satisfies(ex -> assertThat(ex.getMessage()).containsAnyOf("chk_projections_status", "projections_projection_status_check"));
    }

    @Test
    @DisplayName("Unique normalized index uk_projections_normalized_name rejects case and whitespace variants")
    void testProjectionNormalizedIndexRejection() {
        String baseName = "NormProj_" + java.util.UUID.randomUUID().toString().substring(0, 6);
        jdbcTemplate.execute("INSERT INTO projections (projection_name, projection_status, created_at, updated_at) VALUES ('" + baseName + "', 'ACTIVE', NOW(), NOW())");
        Long id = jdbcTemplate.queryForObject("SELECT projection_id FROM projections WHERE projection_name = ?", Long.class, baseName);
        registry.registerProjection(id);

        assertThatThrownBy(() -> {
            jdbcTemplate.execute("INSERT INTO projections (projection_name, projection_status, created_at, updated_at) VALUES ('  " + baseName.toLowerCase() + "  ', 'ACTIVE', NOW(), NOW())");
        }).satisfies(ex -> assertThat(ex.getMessage()).containsAnyOf("uk_projections_normalized_name", "projections_lower_idx"));
    }
}
