package com.cineswift.movie.internal.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;

@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class MovieReleaseId implements Serializable {

    @Column(name = "movie_id")
    private Long movieId;

    @Column(name = "movie_release_id")
    private Long movieReleaseId;
}
