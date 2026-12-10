package com.cineswift.movie.internal.mapper;

import com.cineswift.movie.api.dto.GenreResponse;
import com.cineswift.movie.internal.model.Genre;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface GenreMapper {

    GenreResponse toResponse(Genre genre);

    List<GenreResponse> toResponseList(List<Genre> genres);
}
