package com.cineswift.movie.api.dto;

import com.cineswift.movie.api.model.GenreStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode
public class GenreResponse {

    private Long genreId;
    private String genreName;
    private GenreStatus genreStatus;
}
