package com.cineswift.movie.internal.mapper;

import com.cineswift.movie.api.dto.MovieResponse;
import com.cineswift.movie.internal.model.Movie;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring", uses = {GenreMapper.class})
public interface MovieMapper {

    MovieResponse toResponse(Movie movie);

    List<MovieResponse> toResponseList(List<Movie> movies);
}
