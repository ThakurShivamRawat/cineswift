package com.cineswift.common.util;

import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;

class DatabaseConstraintUtilsTest {

    @Test
    @DisplayName("Matches constraint name from Hibernate ConstraintViolationException")
    void matchesFromConstraintViolationException() {
        SQLException sqlEx = new SQLException("ERROR: duplicate key value violates unique constraint \"uk_projections_projection_name\"", "23505");
        ConstraintViolationException cve = new ConstraintViolationException("could not execute statement", sqlEx, "uk_projections_projection_name");

        assertThat(DatabaseConstraintUtils.isConstraintViolation(cve, "uk_projections_projection_name")).isTrue();
        assertThat(DatabaseConstraintUtils.isConstraintViolation(cve, "UK_PROJECTIONS_PROJECTION_NAME")).isTrue();
        assertThat(DatabaseConstraintUtils.isConstraintViolation(cve, "projections_pkey")).isFalse();
        assertThat(DatabaseConstraintUtils.isConstraintViolation(cve, "fk_shows_movie_projection")).isFalse();
    }

    @Test
    @DisplayName("Matches constraint name from SQLException message when constraint name is in message")
    void matchesFromSqlExceptionMessage() {
        SQLException sqlEx = new SQLException("ERROR: insert or update on table \"shows\" violates foreign key constraint \"fk_shows_movie_projection\"", "23503");
        RuntimeException wrapped = new RuntimeException("Nested error", sqlEx);

        assertThat(DatabaseConstraintUtils.isConstraintViolation(wrapped, "fk_shows_movie_projection")).isTrue();
        assertThat(DatabaseConstraintUtils.isConstraintViolation(wrapped, "uk_projections_projection_name")).isFalse();
        assertThat(DatabaseConstraintUtils.isConstraintViolation(wrapped, "shows_pkey")).isFalse();
    }

    @Test
    @DisplayName("Does not falsely match primary key violation against unique constraint")
    void doesNotFalselyMatchPk() {
        SQLException sqlEx = new SQLException("ERROR: duplicate key value violates unique constraint \"projections_pkey\"", "23505");
        ConstraintViolationException cve = new ConstraintViolationException("could not execute statement", sqlEx, "projections_pkey");

        assertThat(DatabaseConstraintUtils.isConstraintViolation(cve, "uk_projections_projection_name")).isFalse();
        assertThat(DatabaseConstraintUtils.isConstraintViolation(cve, "projections_pkey")).isTrue();
    }

    @Test
    @DisplayName("Does not falsely match generic substrings or error codes")
    void doesNotFalselyMatchSubstrings() {
        SQLException sqlEx = new SQLException("ERROR: syntax error at or near shows table", "42601");
        RuntimeException wrapped = new RuntimeException("shows projection 23505 generic error", sqlEx);

        assertThat(DatabaseConstraintUtils.isConstraintViolation(wrapped, "fk_shows_auditorium")).isFalse();
        assertThat(DatabaseConstraintUtils.isConstraintViolation(wrapped, "uk_projections_projection_name")).isFalse();
        assertThat(DatabaseConstraintUtils.isConstraintViolation(wrapped, "23505")).isFalse();
    }

    @Test
    @DisplayName("Handles null and empty inputs safely without exceptions")
    void handlesNullSafely() {
        assertThat(DatabaseConstraintUtils.isConstraintViolation(null, "some_constraint")).isFalse();
        assertThat(DatabaseConstraintUtils.isConstraintViolation(new RuntimeException("generic"), (String[]) null)).isFalse();
        assertThat(DatabaseConstraintUtils.isConstraintViolation(new RuntimeException("generic"))).isFalse();
        assertThat(DatabaseConstraintUtils.isConstraintViolation(new RuntimeException("generic"), "")).isFalse();
        assertThat(DatabaseConstraintUtils.isConstraintViolation(new RuntimeException("generic"), "   ")).isFalse();
    }
}

