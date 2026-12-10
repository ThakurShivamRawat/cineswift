package com.cineswift.movie.internal.schema;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Component
@Order(3)
@RequiredArgsConstructor
@Slf4j
public class MovieDatabaseInitializer implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;

    @Override
    public void run(ApplicationArguments args) {
        log.info("Verifying and initializing database constraints and indexes for movie module...");

        ensureMovieStatusColumn();
        ensureReleaseStatusColumn();
        ensureGenreStatusColumn();
        ensureLanguageStatusColumn();
        ensureCertificateStatusColumn();
        ensureCertificateSymbolColumn();
        ensureProjectionStatusColumn();
        ensureProjectionNameColumnLength();

        ensureCheckConstraint(
                "movies",
                "chk_movies_status",
                List.of("movie_status", "ACTIVE", "INACTIVE"),
                "ALTER TABLE movies ADD CONSTRAINT chk_movies_status CHECK (movie_status IN ('ACTIVE', 'INACTIVE'))"
        );

        ensureCheckConstraint(
                "movie_releases",
                "chk_movie_releases_status",
                List.of("release_status", "ACTIVE", "INACTIVE"),
                "ALTER TABLE movie_releases ADD CONSTRAINT chk_movie_releases_status CHECK (release_status IN ('ACTIVE', 'INACTIVE'))"
        );

        ensureCheckConstraint(
                "genres",
                "chk_genres_status",
                List.of("genre_status", "ACTIVE", "INACTIVE"),
                "ALTER TABLE genres ADD CONSTRAINT chk_genres_status CHECK (genre_status IN ('ACTIVE', 'INACTIVE'))"
        );

        ensureCheckConstraint(
                "languages",
                "chk_languages_status",
                List.of("language_status", "ACTIVE", "INACTIVE"),
                "ALTER TABLE languages ADD CONSTRAINT chk_languages_status CHECK (language_status IN ('ACTIVE', 'INACTIVE'))"
        );

        ensureCheckConstraint(
                "certificates",
                "chk_certificates_status",
                List.of("certificate_status", "ACTIVE", "INACTIVE"),
                "ALTER TABLE certificates ADD CONSTRAINT chk_certificates_status CHECK (certificate_status IN ('ACTIVE', 'INACTIVE'))"
        );

        ensureCheckConstraint(
                "projections",
                "chk_projections_status",
                List.of("projection_status", "ACTIVE", "INACTIVE"),
                "ALTER TABLE projections ADD CONSTRAINT chk_projections_status CHECK (projection_status IN ('ACTIVE', 'INACTIVE'))"
        );

        ensureIndex(
                "shows",
                "idx_shows_movie_status",
                List.of("movie_id", "show_status"),
                "CREATE INDEX idx_shows_movie_status ON shows (movie_id, show_status)"
        );

        ensureIndex(
                "shows",
                "idx_shows_movie_release_status",
                List.of("movie_id", "movie_release_id", "show_status"),
                "CREATE INDEX idx_shows_movie_release_status ON shows (movie_id, movie_release_id, show_status)"
        );

        ensureIndex(
                "movies",
                "idx_movies_status_title_id",
                List.of("movie_status", "movie_title", "movie_id"),
                "CREATE INDEX idx_movies_status_title_id ON movies (movie_status, movie_title, movie_id)"
        );

        ensureIndex(
                "movie_releases",
                "idx_movie_releases_movie_status",
                List.of("movie_id", "release_status"),
                "CREATE INDEX idx_movie_releases_movie_status ON movie_releases (movie_id, release_status)"
        );

        ensureNormalizedGenreIndex();
        ensureNormalizedLanguageIndex();
        removeRedundantRawLanguageUniqueConstraint();
        ensureNormalizedCertificateIndex();
        removeRedundantRawCertificateUniqueConstraint();
        ensureNormalizedProjectionIndex();
        removeRedundantRawProjectionUniqueConstraint();
        ensurePosterConstraintsAndIndexes();

        log.info("Movie database constraints and indexes successfully verified in PostgreSQL catalog.");
    }

    private void ensureMovieStatusColumn() {
        try {
            jdbcTemplate.execute("ALTER TABLE movies ADD COLUMN IF NOT EXISTS movie_status VARCHAR(20) DEFAULT 'ACTIVE'");
            jdbcTemplate.execute("UPDATE movies SET movie_status = 'ACTIVE' WHERE movie_status IS NULL OR movie_status = ''");
            jdbcTemplate.execute("ALTER TABLE movies ALTER COLUMN movie_status SET DEFAULT 'ACTIVE'");
            jdbcTemplate.execute("ALTER TABLE movies ALTER COLUMN movie_status SET NOT NULL");
            log.info("Verified movies.movie_status column, DEFAULT 'ACTIVE', and NOT NULL constraint.");
        } catch (Exception ex) {
            log.error("Could not ensure movies.movie_status column: {}", ex.getMessage(), ex);
            throw new IllegalStateException("Failed to verify movies.movie_status in database", ex);
        }
    }

    private void ensureReleaseStatusColumn() {
        try {
            jdbcTemplate.execute("ALTER TABLE movie_releases ADD COLUMN IF NOT EXISTS release_status VARCHAR(20) DEFAULT 'ACTIVE'");
            jdbcTemplate.execute("UPDATE movie_releases SET release_status = 'ACTIVE' WHERE release_status IS NULL OR release_status = ''");
            jdbcTemplate.execute("ALTER TABLE movie_releases ALTER COLUMN release_status SET DEFAULT 'ACTIVE'");
            jdbcTemplate.execute("ALTER TABLE movie_releases ALTER COLUMN release_status SET NOT NULL");
            log.info("Verified movie_releases.release_status column, DEFAULT 'ACTIVE', and NOT NULL constraint.");
        } catch (Exception ex) {
            log.error("Could not ensure movie_releases.release_status column: {}", ex.getMessage(), ex);
            throw new IllegalStateException("Failed to verify movie_releases.release_status in database", ex);
        }
    }

    private void ensureGenreStatusColumn() {
        try {
            jdbcTemplate.execute("ALTER TABLE genres ADD COLUMN IF NOT EXISTS genre_status VARCHAR(20) DEFAULT 'ACTIVE'");
            jdbcTemplate.execute("UPDATE genres SET genre_status = 'ACTIVE' WHERE genre_status IS NULL OR genre_status = ''");

            String query = """
                    SELECT character_maximum_length, is_nullable
                    FROM information_schema.columns
                    WHERE table_schema = current_schema() AND table_name = 'genres' AND column_name = 'genre_status'
                    """;
            List<Map<String, Object>> cols = jdbcTemplate.queryForList(query);
            if (!cols.isEmpty()) {
                Number maxLength = (Number) cols.getFirst().get("character_maximum_length");
                String isNullable = (String) cols.getFirst().get("is_nullable");

                if (maxLength == null || maxLength.intValue() != 20) {
                    log.info("genres.genre_status column length is {}. Checking for values exceeding 20 characters before narrowing...", maxLength);
                    checkNoGenreStatusesExceedingLength(20);
                    jdbcTemplate.execute("ALTER TABLE genres ALTER COLUMN genre_status TYPE VARCHAR(20)");
                }
                if ("YES".equalsIgnoreCase(isNullable)) {
                    jdbcTemplate.execute("ALTER TABLE genres ALTER COLUMN genre_status SET NOT NULL");
                }
            } else {
                jdbcTemplate.execute("ALTER TABLE genres ALTER COLUMN genre_status TYPE VARCHAR(20)");
                jdbcTemplate.execute("ALTER TABLE genres ALTER COLUMN genre_status SET NOT NULL");
            }
            jdbcTemplate.execute("ALTER TABLE genres ALTER COLUMN genre_status SET DEFAULT 'ACTIVE'");

            // Verify final column definition in catalog
            List<Map<String, Object>> verifiedCols = jdbcTemplate.queryForList(query);
            if (verifiedCols.isEmpty() ||
                    ((Number) verifiedCols.getFirst().get("character_maximum_length")).intValue() != 20 ||
                    "YES".equalsIgnoreCase((String) verifiedCols.getFirst().get("is_nullable"))) {
                throw new IllegalStateException("Database startup aborted: genres.genre_status could not be verified as VARCHAR(20) NOT NULL");
            }
            log.info("Verified genres.genre_status column as VARCHAR(20) NOT NULL, DEFAULT 'ACTIVE'.");
        } catch (Exception ex) {
            log.error("Could not ensure genres.genre_status column: {}", ex.getMessage(), ex);
            throw new IllegalStateException("Failed to verify genres.genre_status in database", ex);
        }
    }

    private void checkNoGenreStatusesExceedingLength(int maxLen) {
        String query = """
                SELECT genre_id, genre_name, genre_status, char_length(genre_status) AS len
                FROM genres
                WHERE char_length(genre_status) > ?
                ORDER BY genre_id
                """;
        List<Map<String, Object>> results = jdbcTemplate.queryForList(query, maxLen);
        if (!results.isEmpty()) {
            StringBuilder sb = new StringBuilder("Cannot narrow genres.genre_status to VARCHAR(" + maxLen + ") due to exceeding statuses in database:\n");
            for (Map<String, Object> row : results) {
                sb.append(String.format(" - ID: %s | Name: '%s' | Status: '%s' | Length: %s\n",
                        row.get("genre_id"), row.get("genre_name"), row.get("genre_status"), row.get("len")));
            }
            log.error(sb.toString());
            throw new IllegalStateException(sb.toString());
        }
    }

    private void ensureLanguageStatusColumn() {
        try {
            jdbcTemplate.execute("ALTER TABLE languages ADD COLUMN IF NOT EXISTS language_status VARCHAR(20) DEFAULT 'ACTIVE'");
            jdbcTemplate.execute("UPDATE languages SET language_status = 'ACTIVE' WHERE language_status IS NULL OR language_status = ''");
            jdbcTemplate.execute("ALTER TABLE languages ALTER COLUMN language_status TYPE VARCHAR(20)");
            jdbcTemplate.execute("ALTER TABLE languages ALTER COLUMN language_status SET DEFAULT 'ACTIVE'");
            jdbcTemplate.execute("ALTER TABLE languages ALTER COLUMN language_status SET NOT NULL");
            log.info("Verified languages.language_status column, VARCHAR(20), DEFAULT 'ACTIVE', and NOT NULL constraint.");
        } catch (Exception ex) {
            log.error("Could not ensure languages.language_status column: {}", ex.getMessage(), ex);
            throw new IllegalStateException("Failed to verify languages.language_status in database", ex);
        }
    }

    private void ensureCertificateStatusColumn() {
        try {
            jdbcTemplate.execute("ALTER TABLE certificates ADD COLUMN IF NOT EXISTS certificate_status VARCHAR(20) DEFAULT 'ACTIVE'");
            jdbcTemplate.execute("UPDATE certificates SET certificate_status = 'ACTIVE' WHERE certificate_status IS NULL OR certificate_status = ''");
            jdbcTemplate.execute("ALTER TABLE certificates ALTER COLUMN certificate_status TYPE VARCHAR(20)");
            jdbcTemplate.execute("ALTER TABLE certificates ALTER COLUMN certificate_status SET DEFAULT 'ACTIVE'");
            jdbcTemplate.execute("ALTER TABLE certificates ALTER COLUMN certificate_status SET NOT NULL");
            log.info("Verified certificates.certificate_status column, VARCHAR(20), DEFAULT 'ACTIVE', and NOT NULL constraint.");
        } catch (Exception ex) {
            log.error("Could not ensure certificates.certificate_status column: {}", ex.getMessage(), ex);
            throw new IllegalStateException("Failed to verify certificates.certificate_status in database", ex);
        }
    }

    private void ensureCertificateSymbolColumn() {
        try {
            String query = """
                    SELECT character_maximum_length, is_nullable
                    FROM information_schema.columns
                    WHERE table_schema = current_schema() AND table_name = 'certificates' AND column_name = 'certificate_symbol'
                    """;
            List<Map<String, Object>> cols = jdbcTemplate.queryForList(query);
            if (!cols.isEmpty()) {
                Map<String, Object> col = cols.getFirst();
                Number maxLength = (Number) col.get("character_maximum_length");
                String isNullable = (String) col.get("is_nullable");

                if (maxLength == null || maxLength.intValue() != 50) {
                    log.info("certificates.certificate_symbol column length is {}. Checking for values exceeding 50 characters before narrowing...", maxLength);
                    checkNoCertificateSymbolsExceedingLength(50);
                    jdbcTemplate.execute("ALTER TABLE certificates ALTER COLUMN certificate_symbol TYPE VARCHAR(50)");
                }
                if ("YES".equalsIgnoreCase(isNullable)) {
                    jdbcTemplate.execute("ALTER TABLE certificates ALTER COLUMN certificate_symbol SET NOT NULL");
                }

                // Verify final column definition in catalog
                List<Map<String, Object>> verifiedCols = jdbcTemplate.queryForList(query);
                if (verifiedCols.isEmpty() ||
                        ((Number) verifiedCols.getFirst().get("character_maximum_length")).intValue() != 50 ||
                        "YES".equalsIgnoreCase((String) verifiedCols.getFirst().get("is_nullable"))) {
                    throw new IllegalStateException("Database startup aborted: certificates.certificate_symbol could not be verified as VARCHAR(50) NOT NULL");
                }
                log.info("Verified certificates.certificate_symbol column as VARCHAR(50) NOT NULL.");
            }
        } catch (Exception ex) {
            log.error("Could not ensure certificates.certificate_symbol column: {}", ex.getMessage(), ex);
            throw new IllegalStateException("Failed to verify certificates.certificate_symbol in database", ex);
        }
    }

    private void checkNoCertificateSymbolsExceedingLength(int maxLen) {
        String query = """
                SELECT certificate_id, certificate_symbol, char_length(certificate_symbol) AS len
                FROM certificates
                WHERE char_length(certificate_symbol) > ?
                ORDER BY certificate_id
                """;
        List<Map<String, Object>> results = jdbcTemplate.queryForList(query, maxLen);
        if (!results.isEmpty()) {
            StringBuilder sb = new StringBuilder("Cannot narrow certificates.certificate_symbol to VARCHAR(" + maxLen + ") due to exceeding symbols in database:\n");
            for (Map<String, Object> row : results) {
                sb.append(String.format(" - ID: %s | Symbol: '%s' | Length: %s\n",
                        row.get("certificate_id"), row.get("certificate_symbol"), row.get("len")));
            }
            log.error(sb.toString());
            throw new IllegalStateException(sb.toString());
        }
    }

    private void ensureNormalizedGenreIndex() {
        Map<String, Object> indexMeta = queryNormalizedGenreIndexMetadata();
        boolean valid = isNormalizedGenreIndexValid(indexMeta);

        if (!valid) {
            log.info("Normalized genre unique index is missing or invalid. Checking for duplicates before creation...");
            checkNoDuplicateNormalizedGenres();

            jdbcTemplate.execute("DROP INDEX IF EXISTS uk_genres_normalized_name");
            jdbcTemplate.execute("CREATE UNIQUE INDEX uk_genres_normalized_name ON genres (lower(btrim(genre_name)))");

            indexMeta = queryNormalizedGenreIndexMetadata();
            if (!isNormalizedGenreIndexValid(indexMeta)) {
                throw new IllegalStateException("Database startup aborted: uk_genres_normalized_name on genres could not be verified as a valid unique expression index");
            }
        }
        log.info("Verified unique normalized index uk_genres_normalized_name on genres: {}", indexMeta.get("indexdef"));
    }

    private Map<String, Object> queryNormalizedGenreIndexMetadata() {
        String query = """
                SELECT i.indisunique, pg_get_indexdef(i.indexrelid) AS indexdef, pg_get_expr(i.indexprs, i.indrelid) AS expr
                FROM pg_index i
                JOIN pg_class c ON c.oid = i.indexrelid
                JOIN pg_class t ON t.oid = i.indrelid
                JOIN pg_namespace n ON n.oid = t.relnamespace
                WHERE n.nspname = current_schema() AND t.relname = 'genres' AND c.relname = 'uk_genres_normalized_name'
                """;
        List<Map<String, Object>> results = jdbcTemplate.queryForList(query);
        return results.isEmpty() ? null : results.getFirst();
    }

    private boolean isNormalizedGenreIndexValid(Map<String, Object> meta) {
        if (meta == null) {
            return false;
        }
        Boolean isUnique = (Boolean) meta.get("indisunique");
        if (isUnique == null || !isUnique) {
            return false;
        }
        String expr = (String) meta.get("expr");
        String indexdef = (String) meta.get("indexdef");

        String expressionToCheck = expr != null ? expr.toLowerCase(Locale.ROOT) : (indexdef != null ? indexdef.toLowerCase(Locale.ROOT) : "");
        boolean hasLower = expressionToCheck.contains("lower");
        boolean hasTrim = expressionToCheck.contains("btrim") || expressionToCheck.contains("trim");
        boolean hasColumn = expressionToCheck.contains("genre_name");

        if (!hasLower || !hasTrim || !hasColumn) {
            return false;
        }

        // Must not be a partial index (WHERE clause)
        if (indexdef != null && indexdef.toLowerCase(Locale.ROOT).contains(" where ")) {
            return false;
        }

        return true;
    }

    private void checkNoDuplicateNormalizedGenres() {
        String query = """
                SELECT lower(btrim(genre_name)) AS norm,
                       string_agg(genre_id::text, ', ' ORDER BY genre_id) AS ids,
                       string_agg(genre_name, ', ' ORDER BY genre_id) AS names
                FROM genres
                GROUP BY lower(btrim(genre_name))
                HAVING count(*) > 1
                """;
        List<Map<String, Object>> duplicates = jdbcTemplate.queryForList(query);
        if (!duplicates.isEmpty()) {
            StringBuilder sb = new StringBuilder("Cannot apply unique index uk_genres_normalized_name due to duplicate normalized genre names in database:\n");
            for (Map<String, Object> row : duplicates) {
                sb.append(String.format(" - Normalized: '%s' | IDs: [%s] | Original Names: [%s]\n",
                        row.get("norm"), row.get("ids"), row.get("names")));
            }
            sb.append("Resolve duplicate genres manually before startup.");
            throw new IllegalStateException(sb.toString());
        }
    }

    private void ensureNormalizedLanguageIndex() {
        Map<String, Object> indexMeta = queryNormalizedLanguageIndexMetadata();
        boolean valid = isNormalizedLanguageIndexValid(indexMeta);

        if (!valid) {
            log.info("Normalized language unique index is missing or invalid. Checking for duplicates before creation...");
            checkNoDuplicateNormalizedLanguages();

            jdbcTemplate.execute("DROP INDEX IF EXISTS uk_languages_normalized_name");
            jdbcTemplate.execute("CREATE UNIQUE INDEX uk_languages_normalized_name ON languages (lower(btrim(language_name)))");

            indexMeta = queryNormalizedLanguageIndexMetadata();
            if (!isNormalizedLanguageIndexValid(indexMeta)) {
                throw new IllegalStateException("Database startup aborted: uk_languages_normalized_name on languages could not be verified as a valid unique expression index");
            }
        }
        log.info("Verified unique normalized index uk_languages_normalized_name on languages: {}", indexMeta.get("indexdef"));
    }

    private Map<String, Object> queryNormalizedLanguageIndexMetadata() {
        String query = """
                SELECT i.indisunique,
                       i.indnatts,
                       i.indnkeyatts,
                       pg_get_expr(i.indpred, i.indrelid) AS predicate,
                       pg_get_expr(i.indexprs, i.indrelid) AS expr,
                       pg_get_indexdef(i.indexrelid) AS indexdef
                FROM pg_index i
                JOIN pg_class c ON c.oid = i.indexrelid
                JOIN pg_class t ON t.oid = i.indrelid
                JOIN pg_namespace n ON n.oid = t.relnamespace
                WHERE n.nspname = current_schema() AND t.relname = 'languages' AND c.relname = 'uk_languages_normalized_name'
                """;
        List<Map<String, Object>> results = jdbcTemplate.queryForList(query);
        return results.isEmpty() ? null : results.getFirst();
    }

    private boolean isNormalizedLanguageIndexValid(Map<String, Object> meta) {
        if (meta == null) {
            return false;
        }
        Boolean isUnique = (Boolean) meta.get("indisunique");
        if (isUnique == null || !isUnique) {
            return false;
        }

        // Must be non-partial (predicate IS NULL)
        Object predicate = meta.get("predicate");
        if (predicate != null && !predicate.toString().trim().isEmpty()) {
            return false;
        }

        // Single key attribute (indnatts == 1 && indnkeyatts == 1)
        Number indnatts = (Number) meta.get("indnatts");
        Number indnkeyatts = (Number) meta.get("indnkeyatts");
        if (indnatts == null || indnatts.intValue() != 1 || indnkeyatts == null || indnkeyatts.intValue() != 1) {
            return false;
        }

        String expr = (String) meta.get("expr");
        String indexdef = (String) meta.get("indexdef");
        String expressionToCheck = expr != null ? expr.toLowerCase(Locale.ROOT) : (indexdef != null ? indexdef.toLowerCase(Locale.ROOT) : "");

        boolean hasLower = expressionToCheck.contains("lower");
        boolean hasTrim = expressionToCheck.contains("btrim") || expressionToCheck.contains("trim");
        boolean hasColumn = expressionToCheck.contains("language_name");

        if (!hasLower || !hasTrim || !hasColumn) {
            return false;
        }

        // Must not be a partial index (WHERE clause)
        if (indexdef != null && indexdef.toLowerCase(Locale.ROOT).contains(" where ")) {
            return false;
        }

        return true;
    }

    private void checkNoDuplicateNormalizedLanguages() {
        String query = """
                SELECT lower(btrim(language_name)) AS norm,
                       string_agg(language_id::text, ', ' ORDER BY language_id) AS ids,
                       string_agg(language_name, ', ' ORDER BY language_id) AS names
                FROM languages
                GROUP BY lower(btrim(language_name))
                HAVING count(*) > 1
                """;
        List<Map<String, Object>> duplicates = jdbcTemplate.queryForList(query);
        if (!duplicates.isEmpty()) {
            StringBuilder sb = new StringBuilder("Cannot apply unique index uk_languages_normalized_name due to duplicate normalized language names in database:\n");
            for (Map<String, Object> row : duplicates) {
                sb.append(String.format(" - Normalized: '%s' | IDs: [%s] | Original Names: [%s]\n",
                        row.get("norm"), row.get("ids"), row.get("names")));
            }
            sb.append("Resolve duplicate languages manually before startup.");
            throw new IllegalStateException(sb.toString());
        }
    }

    private void removeRedundantRawLanguageUniqueConstraint() {
        String query = """
                SELECT c.conname, pg_get_constraintdef(c.oid) AS def
                FROM pg_constraint c
                JOIN pg_class t ON c.conrelid = t.oid
                JOIN pg_namespace n ON t.relnamespace = n.oid
                WHERE n.nspname = current_schema() AND t.relname = 'languages' AND c.contype = 'u'
                """;
        List<Map<String, Object>> constraints = jdbcTemplate.queryForList(query);
        for (Map<String, Object> con : constraints) {
            String conName = (String) con.get("conname");
            String def = (String) con.get("def");
            if (def != null) {
                String cleanDef = def.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
                if ("unique(language_name)".equals(cleanDef) || "unique(\"language_name\")".equals(cleanDef)) {
                    log.info("Removing redundant raw-column unique constraint {} on languages ({})", conName, def);
                    jdbcTemplate.execute("ALTER TABLE languages DROP CONSTRAINT " + conName);
                }
            }
        }
    }

    private void ensureNormalizedCertificateIndex() {
        Map<String, Object> indexMeta = queryNormalizedCertificateIndexMetadata();
        boolean valid = isNormalizedCertificateIndexValid(indexMeta);

        if (!valid) {
            log.info("Normalized certificate unique index is missing or invalid. Checking for duplicates before creation...");
            checkNoDuplicateNormalizedCertificates();

            jdbcTemplate.execute("DROP INDEX IF EXISTS uk_certificates_normalized_symbol");
            jdbcTemplate.execute("CREATE UNIQUE INDEX uk_certificates_normalized_symbol ON certificates (lower(btrim(certificate_symbol)))");

            indexMeta = queryNormalizedCertificateIndexMetadata();
            if (!isNormalizedCertificateIndexValid(indexMeta)) {
                throw new IllegalStateException("Database startup aborted: uk_certificates_normalized_symbol on certificates could not be verified as a valid unique expression index");
            }
        }
        log.info("Verified unique normalized index uk_certificates_normalized_symbol on certificates: {}", indexMeta.get("indexdef"));
    }

    private Map<String, Object> queryNormalizedCertificateIndexMetadata() {
        String query = """
                SELECT i.indisunique,
                       i.indisvalid,
                       i.indnatts,
                       i.indnkeyatts,
                       pg_get_expr(i.indpred, i.indrelid) AS predicate,
                       pg_get_expr(i.indexprs, i.indrelid) AS expr,
                       pg_get_indexdef(i.indexrelid) AS indexdef
                FROM pg_index i
                JOIN pg_class c ON c.oid = i.indexrelid
                JOIN pg_class t ON t.oid = i.indrelid
                JOIN pg_namespace n ON n.oid = t.relnamespace
                WHERE n.nspname = current_schema() AND t.relname = 'certificates' AND c.relname = 'uk_certificates_normalized_symbol'
                """;
        List<Map<String, Object>> results = jdbcTemplate.queryForList(query);
        return results.isEmpty() ? null : results.getFirst();
    }

    private boolean isNormalizedCertificateIndexValid(Map<String, Object> meta) {
        if (meta == null) {
            return false;
        }
        Boolean isUnique = (Boolean) meta.get("indisunique");
        if (isUnique == null || !isUnique) {
            return false;
        }

        Boolean isValid = (Boolean) meta.get("indisvalid");
        if (isValid != null && !isValid) {
            return false;
        }

        // Must be non-partial (predicate IS NULL)
        Object predicate = meta.get("predicate");
        if (predicate != null && !predicate.toString().trim().isEmpty()) {
            return false;
        }

        // Single key attribute (indnatts == 1 && indnkeyatts == 1)
        Number indnatts = (Number) meta.get("indnatts");
        Number indnkeyatts = (Number) meta.get("indnkeyatts");
        if (indnatts == null || indnatts.intValue() != 1 || indnkeyatts == null || indnkeyatts.intValue() != 1) {
            return false;
        }

        String expr = (String) meta.get("expr");
        String indexdef = (String) meta.get("indexdef");
        String expressionToCheck = expr != null ? expr.toLowerCase(Locale.ROOT) : (indexdef != null ? indexdef.toLowerCase(Locale.ROOT) : "");

        // Must not be a partial index (WHERE clause)
        if (indexdef != null && indexdef.toLowerCase(Locale.ROOT).contains(" where ")) {
            return false;
        }

        // Clean expr: remove whitespace and casts to check exact expression
        String cleanExpr = expressionToCheck.replaceAll("\\s+", "").replace("::text", "");
        boolean validExpr = cleanExpr.contains("lower(btrim(certificate_symbol))")
                || cleanExpr.contains("lower(btrim((certificate_symbol)))")
                || cleanExpr.contains("lower(trim(certificate_symbol))")
                || cleanExpr.contains("lower(trim((certificate_symbol)))");

        return validExpr;
    }

    private void checkNoDuplicateNormalizedCertificates() {
        String query = """
                SELECT lower(btrim(certificate_symbol)) AS norm,
                       string_agg(certificate_id::text, ', ' ORDER BY certificate_id) AS ids,
                       string_agg(certificate_symbol, ', ' ORDER BY certificate_id) AS symbols
                FROM certificates
                GROUP BY lower(btrim(certificate_symbol))
                HAVING count(*) > 1
                """;
        List<Map<String, Object>> duplicates = jdbcTemplate.queryForList(query);
        if (!duplicates.isEmpty()) {
            StringBuilder sb = new StringBuilder("Cannot apply unique index uk_certificates_normalized_symbol due to duplicate normalized certificate symbols in database:\n");
            for (Map<String, Object> row : duplicates) {
                sb.append(String.format(" - Normalized: '%s' | IDs: [%s] | Original Symbols: [%s]\n",
                        row.get("norm"), row.get("ids"), row.get("symbols")));
            }
            sb.append("Resolve duplicate certificates manually before startup.");
            throw new IllegalStateException(sb.toString());
        }
    }

    private void removeRedundantRawCertificateUniqueConstraint() {
        String query = """
                SELECT c.conname, pg_get_constraintdef(c.oid) AS def
                FROM pg_constraint c
                JOIN pg_class t ON c.conrelid = t.oid
                JOIN pg_namespace n ON t.relnamespace = n.oid
                WHERE n.nspname = current_schema() AND t.relname = 'certificates' AND c.contype = 'u'
                """;
        List<Map<String, Object>> constraints = jdbcTemplate.queryForList(query);
        for (Map<String, Object> con : constraints) {
            String conName = (String) con.get("conname");
            String def = (String) con.get("def");
            if (def != null) {
                String cleanDef = def.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
                if ("unique(certificate_symbol)".equals(cleanDef) || "unique(\"certificate_symbol\")".equals(cleanDef)) {
                    log.info("Removing redundant raw-column unique constraint {} on certificates ({})", conName, def);
                    jdbcTemplate.execute("ALTER TABLE certificates DROP CONSTRAINT " + conName);
                }
            }
        }
    }

    private void ensureProjectionStatusColumn() {
        try {
            jdbcTemplate.execute("ALTER TABLE projections ADD COLUMN IF NOT EXISTS projection_status VARCHAR(20) DEFAULT 'ACTIVE'");
            jdbcTemplate.execute("UPDATE projections SET projection_status = 'ACTIVE' WHERE projection_status IS NULL OR projection_status = ''");

            String query = """
                    SELECT character_maximum_length, is_nullable
                    FROM information_schema.columns
                    WHERE table_schema = current_schema() AND table_name = 'projections' AND column_name = 'projection_status'
                    """;
            List<Map<String, Object>> columns = jdbcTemplate.queryForList(query);
            if (!columns.isEmpty()) {
                Map<String, Object> col = columns.getFirst();
                Number maxLength = (Number) col.get("character_maximum_length");
                String isNullable = (String) col.get("is_nullable");

                if (maxLength == null || maxLength.intValue() != 20) {
                    log.info("Adjusting projections.projection_status column to VARCHAR(20)...");
                    jdbcTemplate.execute("ALTER TABLE projections ALTER COLUMN projection_status TYPE VARCHAR(20)");
                }
                if (!"NO".equalsIgnoreCase(isNullable)) {
                    jdbcTemplate.execute("ALTER TABLE projections ALTER COLUMN projection_status SET NOT NULL");
                }
            }
            jdbcTemplate.execute("ALTER TABLE projections ALTER COLUMN projection_status SET DEFAULT 'ACTIVE'");
            log.info("Verified projections.projection_status column (VARCHAR(20), DEFAULT 'ACTIVE', NOT NULL).");
        } catch (Exception ex) {
            log.error("Could not ensure projections.projection_status column: {}", ex.getMessage(), ex);
            throw new IllegalStateException("Failed to verify projections.projection_status in database", ex);
        }
    }

    private void ensureProjectionNameColumnLength() {
        try {
            String query = """
                    SELECT character_maximum_length, is_nullable
                    FROM information_schema.columns
                    WHERE table_schema = current_schema() AND table_name = 'projections' AND column_name = 'projection_name'
                    """;
            List<Map<String, Object>> columns = jdbcTemplate.queryForList(query);
            if (!columns.isEmpty()) {
                Map<String, Object> col = columns.getFirst();
                Number maxLength = (Number) col.get("character_maximum_length");
                String isNullable = (String) col.get("is_nullable");

                if (maxLength == null || maxLength.intValue() != 100) {
                    Integer countOverLength = jdbcTemplate.queryForObject(
                            "SELECT count(*) FROM projections WHERE char_length(projection_name) > 100", Integer.class);
                    if (countOverLength != null && countOverLength > 0) {
                        throw new IllegalStateException("Cannot narrow projections.projection_name to VARCHAR(100): " + countOverLength + " rows exceed 100 characters");
                    }
                    log.info("Adjusting projections.projection_name column to VARCHAR(100)...");
                    jdbcTemplate.execute("ALTER TABLE projections ALTER COLUMN projection_name TYPE VARCHAR(100)");
                }
                if (!"NO".equalsIgnoreCase(isNullable)) {
                    jdbcTemplate.execute("ALTER TABLE projections ALTER COLUMN projection_name SET NOT NULL");
                }
            }
            log.info("Verified projections.projection_name column (VARCHAR(100), NOT NULL).");
        } catch (Exception ex) {
            log.error("Could not ensure projections.projection_name column: {}", ex.getMessage(), ex);
            throw new IllegalStateException("Failed to verify projections.projection_name in database", ex);
        }
    }

    private void ensureNormalizedProjectionIndex() {
        Map<String, Object> indexMeta = queryNormalizedProjectionIndexMetadata();
        boolean valid = isNormalizedProjectionIndexValid(indexMeta);

        if (!valid) {
            log.info("Normalized projection unique index is missing or invalid. Checking for duplicates before creation...");
            checkNoDuplicateNormalizedProjections();

            jdbcTemplate.execute("DROP INDEX IF EXISTS uk_projections_normalized_name");
            jdbcTemplate.execute("CREATE UNIQUE INDEX uk_projections_normalized_name ON projections (lower(btrim(projection_name)))");

            indexMeta = queryNormalizedProjectionIndexMetadata();
            if (!isNormalizedProjectionIndexValid(indexMeta)) {
                throw new IllegalStateException("Database startup aborted: uk_projections_normalized_name on projections could not be verified as a valid unique expression index");
            }
        }
        log.info("Verified unique normalized index uk_projections_normalized_name on projections: {}", indexMeta.get("indexdef"));
    }

    private Map<String, Object> queryNormalizedProjectionIndexMetadata() {
        String query = """
                SELECT i.indisunique,
                       i.indnatts,
                       i.indnkeyatts,
                       pg_get_expr(i.indpred, i.indrelid) AS predicate,
                       pg_get_expr(i.indexprs, i.indrelid) AS expr,
                       pg_get_indexdef(i.indexrelid) AS indexdef
                FROM pg_index i
                JOIN pg_class c ON c.oid = i.indexrelid
                JOIN pg_class t ON t.oid = i.indrelid
                JOIN pg_namespace n ON t.relnamespace = n.oid
                WHERE n.nspname = current_schema() AND t.relname = 'projections' AND c.relname = 'uk_projections_normalized_name'
                """;
        List<Map<String, Object>> results = jdbcTemplate.queryForList(query);
        return results.isEmpty() ? null : results.getFirst();
    }

    private boolean isNormalizedProjectionIndexValid(Map<String, Object> meta) {
        if (meta == null) {
            return false;
        }
        Boolean isUnique = (Boolean) meta.get("indisunique");
        if (isUnique == null || !isUnique) {
            return false;
        }

        // Must be non-partial (predicate IS NULL)
        Object predicate = meta.get("predicate");
        if (predicate != null && !predicate.toString().trim().isEmpty()) {
            return false;
        }

        // Single key attribute (indnatts == 1 && indnkeyatts == 1)
        Number indnatts = (Number) meta.get("indnatts");
        Number indnkeyatts = (Number) meta.get("indnkeyatts");
        if (indnatts == null || indnatts.intValue() != 1 || indnkeyatts == null || indnkeyatts.intValue() != 1) {
            return false;
        }

        String expr = (String) meta.get("expr");
        String indexdef = (String) meta.get("indexdef");
        String expressionToCheck = expr != null ? expr.toLowerCase(Locale.ROOT) : (indexdef != null ? indexdef.toLowerCase(Locale.ROOT) : "");

        // Must not be a partial index (WHERE clause)
        if (indexdef != null && indexdef.toLowerCase(Locale.ROOT).contains(" where ")) {
            return false;
        }

        // Clean expr: remove whitespace and casts to check exact expression
        String cleanExpr = expressionToCheck.replaceAll("\\s+", "").replace("::text", "");
        boolean validExpr = cleanExpr.contains("lower(btrim(projection_name))")
                || cleanExpr.contains("lower(btrim((projection_name)))")
                || cleanExpr.contains("lower(trim(projection_name))")
                || cleanExpr.contains("lower(trim((projection_name)))");

        return validExpr;
    }

    private void checkNoDuplicateNormalizedProjections() {
        String query = """
                SELECT lower(btrim(projection_name)) AS norm,
                       string_agg(projection_id::text, ', ' ORDER BY projection_id) AS ids,
                       string_agg(projection_name, ', ' ORDER BY projection_id) AS names
                FROM projections
                GROUP BY lower(btrim(projection_name))
                HAVING count(*) > 1
                """;
        List<Map<String, Object>> duplicates = jdbcTemplate.queryForList(query);
        if (!duplicates.isEmpty()) {
            StringBuilder sb = new StringBuilder("Cannot apply unique index uk_projections_normalized_name due to duplicate normalized projection names in database:\n");
            for (Map<String, Object> row : duplicates) {
                sb.append(String.format(" - Normalized: '%s' | IDs: [%s] | Original Names: [%s]\n",
                        row.get("norm"), row.get("ids"), row.get("names")));
            }
            sb.append("Resolve duplicate projections manually before startup.");
            throw new IllegalStateException(sb.toString());
        }
    }

    private void removeRedundantRawProjectionUniqueConstraint() {
        String query = """
                SELECT c.conname, pg_get_constraintdef(c.oid) AS def
                FROM pg_constraint c
                JOIN pg_class t ON c.conrelid = t.oid
                JOIN pg_namespace n ON t.relnamespace = n.oid
                WHERE n.nspname = current_schema() AND t.relname = 'projections' AND c.contype = 'u'
                """;
        List<Map<String, Object>> constraints = jdbcTemplate.queryForList(query);
        for (Map<String, Object> con : constraints) {
            String conName = (String) con.get("conname");
            String def = (String) con.get("def");
            if (def != null) {
                String cleanDef = def.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
                if ("unique(projection_name)".equals(cleanDef) || "unique(\"projection_name\")".equals(cleanDef) || "uk_projections_projection_name".equalsIgnoreCase(conName)) {
                    log.info("Removing redundant raw-column unique constraint {} on projections ({})", conName, def);
                    jdbcTemplate.execute("ALTER TABLE projections DROP CONSTRAINT " + conName);
                }
            }
        }
    }

    private void ensureCheckConstraint(
            String tableName,
            String constraintName,
            List<String> expectedKeywords,
            String alterSql) {

        Map<String, Object> currentCheck = queryCheckMetadata(tableName, constraintName);

        if (currentCheck == null) {
            log.info("Applying missing check constraint: {} on {}", constraintName, tableName);
            jdbcTemplate.execute(alterSql);
            currentCheck = queryCheckMetadata(tableName, constraintName);
        }

        if (currentCheck == null) {
            throw new IllegalStateException(String.format(
                    "Database integrity check failed: check constraint '%s' on '%s' not found after application attempt.",
                    constraintName, tableName));
        }

        Boolean isValidated = (Boolean) currentCheck.get("convalidated");
        String def = (String) currentCheck.get("def");

        if (isValidated == null || !isValidated) {
            throw new IllegalStateException(String.format("Check constraint %s is not validated in PostgreSQL catalog", constraintName));
        }

        if (def == null) {
            throw new IllegalStateException(String.format("Check constraint %s has null definition in PostgreSQL catalog", constraintName));
        }

        if (expectedKeywords != null) {
            String upperDef = def.toUpperCase(Locale.ROOT);
            for (String keyword : expectedKeywords) {
                if (!upperDef.contains(keyword.toUpperCase(Locale.ROOT))) {
                    throw new IllegalStateException(String.format(
                            "Database integrity check failed: check constraint '%s' on '%s' definition '%s' does not contain required keyword '%s'",
                            constraintName, tableName, def, keyword));
                }
            }
        }

        log.info("Verified check constraint {}: definition={}", constraintName, def);
    }

    private void ensureIndex(
            String tableName,
            String indexName,
            List<String> requiredColumnTokensInOrder,
            String createSql) {

        Map<String, Object> indexMeta = queryIndexMetadata(tableName, indexName);
        boolean recreate = false;

        if (indexMeta != null) {
            String indexDef = (String) indexMeta.get("indexdef");
            List<String> actualColumns = parseIndexColumns(indexDef);
            if (!requiredColumnTokensInOrder.equals(actualColumns)) {
                log.warn("Existing index {} on table {} has mismatched columns: actual={}, expected={}. Recreating...",
                        indexName, tableName, actualColumns, requiredColumnTokensInOrder);
                recreate = true;
            }
        } else {
            recreate = true;
        }

        if (recreate) {
            jdbcTemplate.execute("DROP INDEX IF EXISTS " + indexName);
            jdbcTemplate.execute(createSql);
            indexMeta = queryIndexMetadata(tableName, indexName);
        }

        if (indexMeta == null) {
            throw new IllegalStateException(String.format(
                    "Database startup aborted: index %s could not be verified on table %s", indexName, tableName));
        }

        String verifiedDef = (String) indexMeta.get("indexdef");
        List<String> verifiedColumns = parseIndexColumns(verifiedDef);
        if (!requiredColumnTokensInOrder.equals(verifiedColumns)) {
            throw new IllegalStateException(String.format(
                    "Database startup aborted: index %s on table %s does not match required columns: actual=%s, expected=%s",
                    indexName, tableName, verifiedColumns, requiredColumnTokensInOrder));
        }

        log.info("Verified index {} on table {}: {}", indexName, tableName, verifiedDef);
    }

    private List<String> parseIndexColumns(String indexDef) {
        if (indexDef == null) {
            return List.of();
        }
        String lowerDef = indexDef.toLowerCase(Locale.ROOT);
        int openParen = lowerDef.indexOf('(');
        int closeParen = lowerDef.lastIndexOf(')');
        if (openParen == -1 || closeParen == -1 || closeParen <= openParen) {
            return List.of();
        }
        String columnsStr = lowerDef.substring(openParen + 1, closeParen).trim();
        return Arrays.stream(columnsStr.split(","))
                .map(String::trim)
                .map(col -> col.replaceAll("^\"|\"$", ""))
                .toList();
    }

    private Map<String, Object> queryCheckMetadata(String tableName, String constraintName) {
        String query = """
                SELECT c.conname, c.convalidated, pg_get_constraintdef(c.oid) AS def
                FROM pg_constraint c
                JOIN pg_class t ON c.conrelid = t.oid
                JOIN pg_namespace n ON t.relnamespace = n.oid
                WHERE n.nspname = current_schema() AND t.relname = ? AND c.conname = ? AND c.contype = 'c'
                """;
        List<Map<String, Object>> results = jdbcTemplate.queryForList(query, tableName, constraintName);
        return results.isEmpty() ? null : results.getFirst();
    }

    private Map<String, Object> queryIndexMetadata(String tableName, String indexName) {
        String query = """
                SELECT indexname, indexdef
                FROM pg_indexes
                WHERE schemaname = current_schema() AND tablename = ? AND indexname = ?
                """;
        List<Map<String, Object>> results = jdbcTemplate.queryForList(query, tableName, indexName);
        return results.isEmpty() ? null : results.getFirst();
    }

    private void ensurePosterConstraintsAndIndexes() {
        try {
            // Verify uk_movie_posters_movie_url unique constraint
            String ukQuery = """
                SELECT 1 FROM pg_constraint c
                JOIN pg_class t ON c.conrelid = t.oid
                JOIN pg_namespace n ON t.relnamespace = n.oid
                WHERE n.nspname = current_schema() AND t.relname = 'movie_posters' AND c.conname = 'uk_movie_posters_movie_url' AND c.contype = 'u'
            """;
            List<Map<String, Object>> ukList = jdbcTemplate.queryForList(ukQuery);
            if (ukList.isEmpty()) {
                jdbcTemplate.execute("ALTER TABLE movie_posters ADD CONSTRAINT uk_movie_posters_movie_url UNIQUE (movie_id, poster_url)");
                log.info("Created unique constraint uk_movie_posters_movie_url on movie_posters(movie_id, poster_url)");
            }

            // Verify uk_movie_posters_public_id partial index
            String publicIdIdxQuery = """
                SELECT 1 FROM pg_indexes
                WHERE schemaname = current_schema() AND tablename = 'movie_posters' AND indexname = 'uk_movie_posters_public_id'
            """;
            List<Map<String, Object>> pubIdx = jdbcTemplate.queryForList(publicIdIdxQuery);
            if (pubIdx.isEmpty()) {
                jdbcTemplate.execute("CREATE UNIQUE INDEX uk_movie_posters_public_id ON movie_posters (cloudinary_public_id) WHERE cloudinary_public_id IS NOT NULL");
                log.info("Created partial unique index uk_movie_posters_public_id on movie_posters(cloudinary_public_id)");
            }

            // Verify uk_movie_posters_asset_id partial index
            String assetIdIdxQuery = """
                SELECT 1 FROM pg_indexes
                WHERE schemaname = current_schema() AND tablename = 'movie_posters' AND indexname = 'uk_movie_posters_asset_id'
            """;
            List<Map<String, Object>> assetIdx = jdbcTemplate.queryForList(assetIdIdxQuery);
            if (assetIdx.isEmpty()) {
                jdbcTemplate.execute("CREATE UNIQUE INDEX uk_movie_posters_asset_id ON movie_posters (cloudinary_asset_id) WHERE cloudinary_asset_id IS NOT NULL");
                log.info("Created partial unique index uk_movie_posters_asset_id on movie_posters(cloudinary_asset_id)");
            }

            log.info("Verified movie_posters unique constraints and partial indexes in catalog.");
        } catch (Exception ex) {
            log.error("Could not ensure movie_posters constraints/indexes: {}", ex.getMessage(), ex);
            throw new IllegalStateException("Failed to verify movie_posters constraints and indexes in database", ex);
        }
    }
}
