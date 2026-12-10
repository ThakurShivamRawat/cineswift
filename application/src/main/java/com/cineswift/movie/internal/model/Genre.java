package com.cineswift.movie.internal.model;

import com.cineswift.movie.api.model.GenreStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "genres")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Genre {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "genre_id")
    private Long genreId;

    @Column(name = "genre_name", nullable = false, unique = true)
    private String genreName;

    @Enumerated(EnumType.STRING)
    @Column(name = "genre_status", nullable = false, length = 20)
    @Builder.Default
    private GenreStatus genreStatus = GenreStatus.ACTIVE;

    @PrePersist
    public void prePersist() {
        if (this.genreStatus == null) {
            this.genreStatus = GenreStatus.ACTIVE;
        }
    }
}
