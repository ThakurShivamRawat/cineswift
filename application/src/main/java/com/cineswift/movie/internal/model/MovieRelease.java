package com.cineswift.movie.internal.model;

import com.cineswift.movie.api.model.MovieReleaseStatus;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "movie_releases")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MovieRelease {

    @EmbeddedId
    private MovieReleaseId id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId("movieId")
    @JoinColumn(
            name = "movie_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_movie_releases_movie")
    )
    private Movie movie;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "language_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_movie_releases_language")
    )
    private Language language;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "certificate_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_movie_releases_certificate")
    )
    private Certificate certificate;

    @Enumerated(EnumType.STRING)
    @Column(name = "release_status", nullable = false)
    @Builder.Default
    private MovieReleaseStatus releaseStatus = MovieReleaseStatus.ACTIVE;

    @Column(name = "movie_duration", nullable = false)
    private Integer movieDuration;

    @Column(name = "release_date", nullable = false)
    private LocalDate releaseDate;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
        if (this.releaseStatus == null) {
            this.releaseStatus = MovieReleaseStatus.ACTIVE;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = Instant.now();
    }
}
