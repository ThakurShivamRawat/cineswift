package com.cineswift.movie.internal.schema;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

@Component("moviePreJpaDatabaseMigrator")
@RequiredArgsConstructor
@Slf4j
public class MoviePreJpaDatabaseMigrator implements InitializingBean {

    private final DataSource dataSource;

    @Override
    public void afterPropertiesSet() throws Exception {
        log.info("Executing Pre-JPA database migration for movie, movie release, genre, language, and certificate status columns...");
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {

            // Check for genre_status length > 20 before narrowing
            try (ResultSet rs = stmt.executeQuery("SELECT 1 FROM information_schema.columns WHERE table_schema = current_schema() AND table_name = 'genres' AND column_name = 'genre_status'")) {
                if (rs.next()) {
                    String statusLengthCheckSql = """
                        SELECT genre_id, genre_name, genre_status, char_length(genre_status) AS len
                        FROM genres
                        WHERE char_length(genre_status) > 20
                        ORDER BY genre_id
                    """;
                    try (ResultSet rsLen = stmt.executeQuery(statusLengthCheckSql)) {
                        StringBuilder overLength = new StringBuilder();
                        while (rsLen.next()) {
                            overLength.append(String.format(" - Genre ID %d ('%s'): '%s' (length: %d)\n",
                                    rsLen.getLong("genre_id"),
                                    rsLen.getString("genre_name"),
                                    rsLen.getString("genre_status"),
                                    rsLen.getInt("len")));
                        }
                        if (overLength.length() > 0) {
                            String errMsg = "Pre-JPA database migration aborted: genre_status values exceeding 20 characters found in database:\n" + overLength;
                            log.error(errMsg);
                            throw new IllegalStateException(errMsg);
                        }
                    }
                }
            }

            stmt.execute("""
                DO $$
                BEGIN
                    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = current_schema() AND table_name = 'movies') THEN
                        ALTER TABLE movies ADD COLUMN IF NOT EXISTS movie_status VARCHAR(20) DEFAULT 'ACTIVE';
                        UPDATE movies SET movie_status = 'ACTIVE' WHERE movie_status IS NULL OR movie_status = '';
                        ALTER TABLE movies ALTER COLUMN movie_status SET DEFAULT 'ACTIVE';
                        ALTER TABLE movies ALTER COLUMN movie_status SET NOT NULL;
                    END IF;

                    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = current_schema() AND table_name = 'movie_releases') THEN
                        ALTER TABLE movie_releases ADD COLUMN IF NOT EXISTS release_status VARCHAR(20) DEFAULT 'ACTIVE';
                        UPDATE movie_releases SET release_status = 'ACTIVE' WHERE release_status IS NULL OR release_status = '';
                        ALTER TABLE movie_releases ALTER COLUMN release_status SET DEFAULT 'ACTIVE';
                        ALTER TABLE movie_releases ALTER COLUMN release_status SET NOT NULL;
                    END IF;

                    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = current_schema() AND table_name = 'genres') THEN
                        ALTER TABLE genres ADD COLUMN IF NOT EXISTS genre_status VARCHAR(20) DEFAULT 'ACTIVE';
                        UPDATE genres SET genre_status = 'ACTIVE' WHERE genre_status IS NULL OR genre_status = '';
                        ALTER TABLE genres ALTER COLUMN genre_status TYPE VARCHAR(20);
                        ALTER TABLE genres ALTER COLUMN genre_status SET DEFAULT 'ACTIVE';
                        ALTER TABLE genres ALTER COLUMN genre_status SET NOT NULL;

                        IF NOT EXISTS (
                            SELECT 1 FROM pg_constraint c
                            JOIN pg_class t ON c.conrelid = t.oid
                            JOIN pg_namespace n ON t.relnamespace = n.oid
                            WHERE n.nspname = current_schema() AND t.relname = 'genres' AND c.conname = 'chk_genres_status'
                        ) THEN
                            ALTER TABLE genres ADD CONSTRAINT chk_genres_status CHECK (genre_status IN ('ACTIVE', 'INACTIVE'));
                        END IF;
                    END IF;

                    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = current_schema() AND table_name = 'languages') THEN
                        ALTER TABLE languages ADD COLUMN IF NOT EXISTS language_status VARCHAR(20) DEFAULT 'ACTIVE';
                        UPDATE languages SET language_status = 'ACTIVE' WHERE language_status IS NULL OR language_status = '';
                        ALTER TABLE languages ALTER COLUMN language_status TYPE VARCHAR(20);
                        ALTER TABLE languages ALTER COLUMN language_status SET DEFAULT 'ACTIVE';
                        ALTER TABLE languages ALTER COLUMN language_status SET NOT NULL;

                        IF NOT EXISTS (
                            SELECT 1 FROM pg_constraint c
                            JOIN pg_class t ON c.conrelid = t.oid
                            JOIN pg_namespace n ON t.relnamespace = n.oid
                            WHERE n.nspname = current_schema() AND t.relname = 'languages' AND c.conname = 'chk_languages_status'
                        ) THEN
                            ALTER TABLE languages ADD CONSTRAINT chk_languages_status CHECK (language_status IN ('ACTIVE', 'INACTIVE'));
                        END IF;
                    END IF;

                    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = current_schema() AND table_name = 'certificates') THEN
                        ALTER TABLE certificates ADD COLUMN IF NOT EXISTS certificate_status VARCHAR(20) DEFAULT 'ACTIVE';
                        UPDATE certificates SET certificate_status = 'ACTIVE' WHERE certificate_status IS NULL OR certificate_status = '';
                        ALTER TABLE certificates ALTER COLUMN certificate_status TYPE VARCHAR(20);
                        ALTER TABLE certificates ALTER COLUMN certificate_status SET DEFAULT 'ACTIVE';
                        ALTER TABLE certificates ALTER COLUMN certificate_status SET NOT NULL;

                        IF NOT EXISTS (
                            SELECT 1 FROM pg_constraint c
                            JOIN pg_class t ON c.conrelid = t.oid
                            JOIN pg_namespace n ON t.relnamespace = n.oid
                            WHERE n.nspname = current_schema() AND t.relname = 'certificates' AND c.conname = 'chk_certificates_status'
                        ) THEN
                            ALTER TABLE certificates ADD CONSTRAINT chk_certificates_status CHECK (certificate_status IN ('ACTIVE', 'INACTIVE'));
                        END IF;
                    END IF;

                    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = current_schema() AND table_name = 'projections') THEN
                        ALTER TABLE projections ADD COLUMN IF NOT EXISTS projection_status VARCHAR(20) DEFAULT 'ACTIVE';
                        UPDATE projections SET projection_status = 'ACTIVE' WHERE projection_status IS NULL OR projection_status = '';
                        ALTER TABLE projections ALTER COLUMN projection_status TYPE VARCHAR(20);
                        ALTER TABLE projections ALTER COLUMN projection_status SET DEFAULT 'ACTIVE';
                        ALTER TABLE projections ALTER COLUMN projection_status SET NOT NULL;

                        IF NOT EXISTS (
                            SELECT 1 FROM pg_constraint c
                            JOIN pg_class t ON c.conrelid = t.oid
                            JOIN pg_namespace n ON t.relnamespace = n.oid
                            WHERE n.nspname = current_schema() AND t.relname = 'projections' AND c.conname = 'chk_projections_status'
                        ) THEN
                            ALTER TABLE projections ADD CONSTRAINT chk_projections_status CHECK (projection_status IN ('ACTIVE', 'INACTIVE'));
                        END IF;
                    END IF;
                END $$;
            """);

            // Check for duplicate normalized genre names before creating index
            boolean hasGenresTable = false;
            try (ResultSet rs = stmt.executeQuery("SELECT 1 FROM information_schema.tables WHERE table_schema = current_schema() AND table_name = 'genres'")) {
                if (rs.next()) {
                    hasGenresTable = true;
                }
            }

            if (hasGenresTable) {
                String duplicateCheckSql = """
                    SELECT lower(btrim(genre_name)) AS normalized_name,
                           string_agg(genre_id::text || ' (' || genre_name || ')', ', ' ORDER BY genre_id) AS conflicting_genres,
                           count(*) AS cnt
                    FROM genres
                    GROUP BY lower(btrim(genre_name))
                    HAVING count(*) > 1
                """;

                try (ResultSet rs = stmt.executeQuery(duplicateCheckSql)) {
                    StringBuilder conflicts = new StringBuilder();
                    while (rs.next()) {
                        conflicts.append(String.format(" - Normalized name '%s': %s (count: %d)\n",
                                rs.getString("normalized_name"),
                                rs.getString("conflicting_genres"),
                                rs.getInt("cnt")));
                    }
                    if (conflicts.length() > 0) {
                        String errMsg = "Pre-JPA database migration aborted: conflicting duplicate normalized genre names found in database:\n" + conflicts;
                        log.error(errMsg);
                        throw new IllegalStateException(errMsg);
                    }
                }

                stmt.execute("CREATE UNIQUE INDEX IF NOT EXISTS uk_genres_normalized_name ON genres (lower(btrim(genre_name)))");
            }

            // Check for duplicate normalized language names before creating index
            boolean hasLanguagesTable = false;
            try (ResultSet rs = stmt.executeQuery("SELECT 1 FROM information_schema.tables WHERE table_schema = current_schema() AND table_name = 'languages'")) {
                if (rs.next()) {
                    hasLanguagesTable = true;
                }
            }

            if (hasLanguagesTable) {
                String duplicateLanguageCheckSql = """
                    SELECT lower(btrim(language_name)) AS normalized_name,
                           string_agg(language_id::text || ' (' || language_name || ')', ', ' ORDER BY language_id) AS conflicting_languages,
                           count(*) AS cnt
                    FROM languages
                    GROUP BY lower(btrim(language_name))
                    HAVING count(*) > 1
                """;

                try (ResultSet rs = stmt.executeQuery(duplicateLanguageCheckSql)) {
                    StringBuilder conflicts = new StringBuilder();
                    while (rs.next()) {
                        conflicts.append(String.format(" - Normalized name '%s': %s (count: %d)\n",
                                rs.getString("normalized_name"),
                                rs.getString("conflicting_languages"),
                                rs.getInt("cnt")));
                    }
                    if (conflicts.length() > 0) {
                        String errMsg = "Pre-JPA database migration aborted: conflicting duplicate normalized language names found in database:\n" + conflicts;
                        log.error(errMsg);
                        throw new IllegalStateException(errMsg);
                    }
                }

                stmt.execute("CREATE UNIQUE INDEX IF NOT EXISTS uk_languages_normalized_name ON languages (lower(btrim(language_name)))");
            }

            // Check for certificate_symbol length > 50, duplicate normalized certificate symbols, and create normalized unique index
            boolean hasCertificatesTable = false;
            try (ResultSet rs = stmt.executeQuery("SELECT 1 FROM information_schema.tables WHERE table_schema = current_schema() AND table_name = 'certificates'")) {
                if (rs.next()) {
                    hasCertificatesTable = true;
                }
            }

            if (hasCertificatesTable) {
                // Check whether any certificate_symbol exceeds 50 characters
                String lengthCheckSql = """
                    SELECT certificate_id, certificate_symbol, char_length(certificate_symbol) AS len
                    FROM certificates
                    WHERE char_length(certificate_symbol) > 50
                    ORDER BY certificate_id
                """;
                try (ResultSet rs = stmt.executeQuery(lengthCheckSql)) {
                    StringBuilder overLengthSymbols = new StringBuilder();
                    while (rs.next()) {
                        overLengthSymbols.append(String.format(" - Certificate ID %d: '%s' (length: %d)\n",
                                rs.getLong("certificate_id"),
                                rs.getString("certificate_symbol"),
                                rs.getInt("len")));
                    }
                    if (overLengthSymbols.length() > 0) {
                        String errMsg = "Pre-JPA database migration aborted: certificate_symbol values exceeding 50 characters found in database:\n" + overLengthSymbols;
                        log.error(errMsg);
                        throw new IllegalStateException(errMsg);
                    }
                }

                stmt.execute("ALTER TABLE certificates ALTER COLUMN certificate_symbol TYPE VARCHAR(50)");
                stmt.execute("ALTER TABLE certificates ALTER COLUMN certificate_symbol SET NOT NULL");

                // Check for duplicate normalized certificate symbols before creating index
                String duplicateCertificateCheckSql = """
                    SELECT lower(btrim(certificate_symbol)) AS normalized_symbol,
                           string_agg(certificate_id::text || ' (' || certificate_symbol || ')', ', ' ORDER BY certificate_id) AS conflicting_certificates,
                           count(*) AS cnt
                    FROM certificates
                    GROUP BY lower(btrim(certificate_symbol))
                    HAVING count(*) > 1
                """;

                try (ResultSet rs = stmt.executeQuery(duplicateCertificateCheckSql)) {
                    StringBuilder conflicts = new StringBuilder();
                    while (rs.next()) {
                        conflicts.append(String.format(" - Normalized symbol '%s': %s (count: %d)\n",
                                rs.getString("normalized_symbol"),
                                rs.getString("conflicting_certificates"),
                                rs.getInt("cnt")));
                    }
                    if (conflicts.length() > 0) {
                        String errMsg = "Pre-JPA database migration aborted: conflicting duplicate normalized certificate symbols found in database:\n" + conflicts;
                        log.error(errMsg);
                        throw new IllegalStateException(errMsg);
                    }
                }

                stmt.execute("CREATE UNIQUE INDEX IF NOT EXISTS uk_certificates_normalized_symbol ON certificates (lower(btrim(certificate_symbol)))");
            }

            // Check for projection_name length > 100, duplicate normalized projection names, and create normalized unique index
            boolean hasProjectionsTable = false;
            try (ResultSet rs = stmt.executeQuery("SELECT 1 FROM information_schema.tables WHERE table_schema = current_schema() AND table_name = 'projections'")) {
                if (rs.next()) {
                    hasProjectionsTable = true;
                }
            }

            if (hasProjectionsTable) {
                // Check whether any projection_name exceeds 100 characters
                String lengthCheckSql = """
                    SELECT projection_id, projection_name, char_length(projection_name) AS len
                    FROM projections
                    WHERE char_length(projection_name) > 100
                    ORDER BY projection_id
                """;
                try (ResultSet rs = stmt.executeQuery(lengthCheckSql)) {
                    StringBuilder overLengthNames = new StringBuilder();
                    while (rs.next()) {
                        overLengthNames.append(String.format(" - Projection ID %d: '%s' (length: %d)\n",
                                rs.getLong("projection_id"),
                                rs.getString("projection_name"),
                                rs.getInt("len")));
                    }
                    if (overLengthNames.length() > 0) {
                        String errMsg = "Pre-JPA database migration aborted: projection_name values exceeding 100 characters found in database:\n" + overLengthNames;
                        log.error(errMsg);
                        throw new IllegalStateException(errMsg);
                    }
                }

                stmt.execute("ALTER TABLE projections ALTER COLUMN projection_name TYPE VARCHAR(100)");
                stmt.execute("ALTER TABLE projections ALTER COLUMN projection_name SET NOT NULL");

                // Check for duplicate normalized projection names before creating index
                String duplicateProjectionCheckSql = """
                    SELECT lower(btrim(projection_name)) AS normalized_name,
                           string_agg(projection_id::text || ' (' || projection_name || ')', ', ' ORDER BY projection_id) AS conflicting_projections,
                           count(*) AS cnt
                    FROM projections
                    GROUP BY lower(btrim(projection_name))
                    HAVING count(*) > 1
                """;

                try (ResultSet rs = stmt.executeQuery(duplicateProjectionCheckSql)) {
                    StringBuilder conflicts = new StringBuilder();
                    while (rs.next()) {
                        conflicts.append(String.format(" - Normalized name '%s': %s (count: %d)\n",
                                rs.getString("normalized_name"),
                                rs.getString("conflicting_projections"),
                                rs.getInt("cnt")));
                    }
                    if (conflicts.length() > 0) {
                        String errMsg = "Pre-JPA database migration aborted: conflicting duplicate normalized projection names found in database:\n" + conflicts;
                        log.error(errMsg);
                        throw new IllegalStateException(errMsg);
                    }
                }

                stmt.execute("CREATE UNIQUE INDEX IF NOT EXISTS uk_projections_normalized_name ON projections (lower(btrim(projection_name)))");
            }

            migrateMoviePosters(conn, stmt);

            log.info("Pre-JPA database migration for movie, movie release, genre, language, certificate, and projection completed successfully.");
        } catch (Exception ex) {
            log.error("Failed to execute Pre-JPA database migration for movie/genre/language/certificate/projection: {}", ex.getMessage(), ex);
            throw new IllegalStateException("Failed to execute Pre-JPA database migration for movie/genre/language/certificate/projection", ex);
        }
    }

    private void migrateMoviePosters(Connection conn, Statement stmt) throws Exception {
        log.info("Executing Pre-JPA database migration for movie_posters table...");

        boolean hasMoviePostersTable = false;
        try (ResultSet rs = stmt.executeQuery(
                "SELECT 1 FROM information_schema.tables WHERE table_schema = current_schema() AND table_name = 'movie_posters'")) {
            if (rs.next()) {
                hasMoviePostersTable = true;
            }
        }

        if (!hasMoviePostersTable) {
            boolean hasMoviesTable = false;
            try (ResultSet rs = stmt.executeQuery(
                    "SELECT 1 FROM information_schema.tables WHERE table_schema = current_schema() AND table_name = 'movies'")) {
                if (rs.next()) {
                    hasMoviesTable = true;
                }
            }
            if (!hasMoviesTable) {
                log.info("Fresh database detected (movies table absent). Skipping Pre-JPA movie_posters table creation; JPA will create tables cleanly.");
                return;
            }

            log.info("movie_posters table does not exist. Creating movie_posters table with full schema...");
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS movie_posters (
                    poster_id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
                    movie_id BIGINT NOT NULL,
                    poster_url TEXT NOT NULL,
                    cloudinary_public_id VARCHAR(255),
                    cloudinary_asset_id VARCHAR(255),
                    format VARCHAR(20),
                    width INTEGER,
                    height INTEGER,
                    bytes BIGINT,
                    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
                    CONSTRAINT fk_movie_posters_movie FOREIGN KEY (movie_id) REFERENCES movies(movie_id) ON DELETE CASCADE,
                    CONSTRAINT uk_movie_posters_movie_url UNIQUE (movie_id, poster_url)
                )
            """);
            stmt.execute("CREATE UNIQUE INDEX IF NOT EXISTS uk_movie_posters_public_id ON movie_posters (cloudinary_public_id) WHERE cloudinary_public_id IS NOT NULL");
            stmt.execute("CREATE UNIQUE INDEX IF NOT EXISTS uk_movie_posters_asset_id ON movie_posters (cloudinary_asset_id) WHERE cloudinary_asset_id IS NOT NULL");
            log.info("Created movie_posters table with constraints and partial indexes.");
            return;
        }

        // Table exists. Check and add/alter poster_id
        boolean hasPosterId = false;
        try (ResultSet rs = stmt.executeQuery(
                "SELECT 1 FROM information_schema.columns WHERE table_schema = current_schema() AND table_name = 'movie_posters' AND column_name = 'poster_id'")) {
            if (rs.next()) {
                hasPosterId = true;
            }
        }

        if (!hasPosterId) {
            log.info("Adding poster_id identity column to movie_posters...");
            stmt.execute("ALTER TABLE movie_posters ADD COLUMN poster_id BIGINT GENERATED BY DEFAULT AS IDENTITY");
        } else {
            // Check if identity-backed
            String checkIdentitySql = """
                SELECT a.attidentity
                FROM pg_attribute a
                JOIN pg_class t ON a.attrelid = t.oid
                JOIN pg_namespace n ON t.relnamespace = n.oid
                WHERE n.nspname = current_schema() AND t.relname = 'movie_posters' AND a.attname = 'poster_id'
            """;
            try (ResultSet rs = stmt.executeQuery(checkIdentitySql)) {
                if (rs.next()) {
                    String attidentity = rs.getString("attidentity");
                    if (attidentity == null || (!attidentity.equals("d") && !attidentity.equals("a"))) {
                        log.info("Attaching GENERATED BY DEFAULT AS IDENTITY to existing poster_id column...");
                        stmt.execute("ALTER TABLE movie_posters ALTER COLUMN poster_id ADD GENERATED BY DEFAULT AS IDENTITY");
                    }
                }
            }
        }

        // Inspect Primary Key constraints
        String pkQuery = """
            SELECT c.conname, pg_get_constraintdef(c.oid) AS def
            FROM pg_constraint c
            JOIN pg_class t ON c.conrelid = t.oid
            JOIN pg_namespace n ON t.relnamespace = n.oid
            WHERE n.nspname = current_schema() AND t.relname = 'movie_posters' AND c.contype = 'p'
        """;
        java.util.List<String> dropPkConstraints = new java.util.ArrayList<>();
        boolean hasCorrectPk = false;
        try (ResultSet rs = stmt.executeQuery(pkQuery)) {
            while (rs.next()) {
                String conname = rs.getString("conname");
                String def = rs.getString("def");
                if (def != null && def.equalsIgnoreCase("PRIMARY KEY (poster_id)")) {
                    hasCorrectPk = true;
                } else {
                    dropPkConstraints.add(conname);
                }
            }
        }
        for (String conname : dropPkConstraints) {
            log.info("Dropping legacy primary key constraint '{}' from movie_posters...", conname);
            stmt.execute("ALTER TABLE movie_posters DROP CONSTRAINT \"" + conname + "\"");
        }
        if (!hasCorrectPk) {
            log.info("Adding primary key constraint movie_posters_pkey on poster_id...");
            stmt.execute("ALTER TABLE movie_posters ADD CONSTRAINT movie_posters_pkey PRIMARY KEY (poster_id)");
        }

        // Inspect and add Unique constraint on (movie_id, poster_url)
        String ukQuery = """
            SELECT c.conname, pg_get_constraintdef(c.oid) AS def
            FROM pg_constraint c
            JOIN pg_class t ON c.conrelid = t.oid
            JOIN pg_namespace n ON t.relnamespace = n.oid
            WHERE n.nspname = current_schema() AND t.relname = 'movie_posters' AND c.contype = 'u'
        """;
        boolean hasMovieUrlUnique = false;
        try (ResultSet rs = stmt.executeQuery(ukQuery)) {
            while (rs.next()) {
                String def = rs.getString("def");
                if (def != null && def.toLowerCase().contains("movie_id") && def.toLowerCase().contains("poster_url")) {
                    hasMovieUrlUnique = true;
                    break;
                }
            }
        }
        if (!hasMovieUrlUnique) {
            log.info("Adding unique constraint uk_movie_posters_movie_url (movie_id, poster_url)...");
            stmt.execute("ALTER TABLE movie_posters ADD CONSTRAINT uk_movie_posters_movie_url UNIQUE (movie_id, poster_url)");
        }

        // Check poster_url column type
        String colTypeQuery = """
            SELECT data_type FROM information_schema.columns
            WHERE table_schema = current_schema() AND table_name = 'movie_posters' AND column_name = 'poster_url'
        """;
        try (ResultSet rs = stmt.executeQuery(colTypeQuery)) {
            if (rs.next()) {
                String dataType = rs.getString("data_type");
                if (dataType != null && !dataType.equalsIgnoreCase("text")) {
                    log.info("Widening movie_posters.poster_url from {} to TEXT...", dataType);
                    stmt.execute("ALTER TABLE movie_posters ALTER COLUMN poster_url TYPE TEXT");
                }
            }
        }

        // Nullable Cloudinary & metadata columns
        stmt.execute("ALTER TABLE movie_posters ADD COLUMN IF NOT EXISTS cloudinary_public_id VARCHAR(255)");
        stmt.execute("ALTER TABLE movie_posters ADD COLUMN IF NOT EXISTS cloudinary_asset_id VARCHAR(255)");
        stmt.execute("ALTER TABLE movie_posters ADD COLUMN IF NOT EXISTS format VARCHAR(20)");
        stmt.execute("ALTER TABLE movie_posters ADD COLUMN IF NOT EXISTS width INTEGER");
        stmt.execute("ALTER TABLE movie_posters ADD COLUMN IF NOT EXISTS height INTEGER");
        stmt.execute("ALTER TABLE movie_posters ADD COLUMN IF NOT EXISTS bytes BIGINT");
        stmt.execute("ALTER TABLE movie_posters ADD COLUMN IF NOT EXISTS created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL");

        // Partial unique indexes
        stmt.execute("CREATE UNIQUE INDEX IF NOT EXISTS uk_movie_posters_public_id ON movie_posters (cloudinary_public_id) WHERE cloudinary_public_id IS NOT NULL");
        stmt.execute("CREATE UNIQUE INDEX IF NOT EXISTS uk_movie_posters_asset_id ON movie_posters (cloudinary_asset_id) WHERE cloudinary_asset_id IS NOT NULL");

        // Foreign Key Inspection & CASCADE Replacement
        String fkQuery = """
            SELECT c.conname, c.confdeltype
            FROM pg_constraint c
            JOIN pg_class t ON c.conrelid = t.oid
            JOIN pg_namespace n ON t.relnamespace = n.oid
            WHERE n.nspname = current_schema() AND t.relname = 'movie_posters' AND c.contype = 'f'
        """;
        java.util.List<String> nonCascadeFks = new java.util.ArrayList<>();
        boolean hasCascadeFk = false;
        try (ResultSet rs = stmt.executeQuery(fkQuery)) {
            while (rs.next()) {
                String conname = rs.getString("conname");
                String confdeltype = rs.getString("confdeltype");
                if ("c".equalsIgnoreCase(confdeltype)) {
                    hasCascadeFk = true;
                } else {
                    nonCascadeFks.add(conname);
                }
            }
        }
        for (String nonCascadeFk : nonCascadeFks) {
            log.info("Dropping non-CASCADE foreign key '{}' from movie_posters...", nonCascadeFk);
            stmt.execute("ALTER TABLE movie_posters DROP CONSTRAINT \"" + nonCascadeFk + "\"");
        }
        if (!hasCascadeFk) {
            log.info("Adding foreign key fk_movie_posters_movie with ON DELETE CASCADE...");
            stmt.execute("ALTER TABLE movie_posters ADD CONSTRAINT fk_movie_posters_movie FOREIGN KEY (movie_id) REFERENCES movies(movie_id) ON DELETE CASCADE");
        }

        // Identity Sequence Alignment with pg_get_serial_sequence
        stmt.execute("""
            DO $$
            DECLARE
                seq_name text;
                max_id bigint;
            BEGIN
                seq_name := pg_get_serial_sequence('movie_posters', 'poster_id');
                IF seq_name IS NOT NULL THEN
                    SELECT COALESCE(MAX(poster_id), 0) INTO max_id FROM movie_posters;
                    IF max_id > 0 THEN
                        PERFORM setval(seq_name, max_id, true);
                    ELSE
                        PERFORM setval(seq_name, 1, false);
                    END IF;
                END IF;
            END $$;
        """);

        log.info("Pre-JPA database migration for movie_posters completed successfully.");
    }
}
