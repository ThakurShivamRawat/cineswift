package com.cineswift.movie.internal.model;

import com.cineswift.movie.api.model.MovieStatus;
import jakarta.persistence.CascadeType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Entity
@Table(name = "movies")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Movie {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "movie_id")
    private Long movieId;

    @Column(name = "movie_title", nullable = false)
    private String movieTitle;

    @Column(name = "movie_description", columnDefinition = "TEXT")
    private String movieDescription;

    @Enumerated(EnumType.STRING)
    @Column(name = "movie_status", nullable = false)
    @Builder.Default
    private MovieStatus movieStatus = MovieStatus.ACTIVE;

    @OneToMany(mappedBy = "movie", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("posterId ASC")
    @Builder.Default
    private List<MoviePoster> posters = new ArrayList<>();

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(
            name = "movie_trailers",
            joinColumns = @JoinColumn(name = "movie_id", foreignKey = @ForeignKey(name = "fk_movie_trailers_movie"))
    )
    @Column(name = "trailer_url", nullable = false)
    @Builder.Default
    private Set<String> trailerUrls = new HashSet<>();

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
            name = "movie_genre",
            joinColumns = @JoinColumn(name = "movie_id", foreignKey = @ForeignKey(name = "fk_movie_genre_movie")),
            inverseJoinColumns = @JoinColumn(name = "genre_id", foreignKey = @ForeignKey(name = "fk_movie_genre_genre"))
    )
    @Builder.Default
    private Set<Genre> genres = new HashSet<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public Set<String> getPosterUrls() {
        if (posters == null) {
            return Collections.emptySet();
        }
        return posters.stream()
                .sorted(Comparator.comparing(MoviePoster::getPosterId, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(MoviePoster::getPosterUrl)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    public void setPosterUrls(Collection<String> urls) {
        if (this.posters == null) {
            this.posters = new ArrayList<>();
        } else {
            this.posters.clear();
        }
        if (urls != null) {
            for (String url : urls) {
                addPoster(MoviePoster.builder().posterUrl(url).build());
            }
        }
    }

    public void addPoster(MoviePoster poster) {
        if (poster == null) {
            return;
        }
        if (this.posters == null) {
            this.posters = new ArrayList<>();
        }
        poster.setMovie(this);
        this.posters.add(poster);
    }

    public void removePoster(MoviePoster poster) {
        if (poster == null || this.posters == null) {
            return;
        }
        this.posters.remove(poster);
        poster.setMovie(null);
    }

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
        if (this.movieStatus == null) {
            this.movieStatus = MovieStatus.ACTIVE;
        }
        if (this.posters == null) {
            this.posters = new ArrayList<>();
        } else {
            for (MoviePoster poster : this.posters) {
                if (poster.getMovie() == null) {
                    poster.setMovie(this);
                }
            }
        }
        if (this.trailerUrls == null) {
            this.trailerUrls = new HashSet<>();
        }
        if (this.genres == null) {
            this.genres = new HashSet<>();
        }
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public static class MovieBuilder {
        public MovieBuilder posterUrls(Collection<String> posterUrls) {
            List<MoviePoster> list = new ArrayList<>();
            if (posterUrls != null) {
                for (String url : posterUrls) {
                    list.add(MoviePoster.builder().posterUrl(url).build());
                }
            }
            return posters(list);
        }
    }
}
