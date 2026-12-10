package com.cineswift.movie.internal.mapper;

import com.cineswift.movie.api.dto.MovieReleaseResponse;
import com.cineswift.movie.internal.model.MovieRelease;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

@Mapper(componentModel = "spring", uses = {LanguageMapper.class, CertificateMapper.class})
public interface MovieReleaseMapper {

    @Mapping(target = "movieId", source = "id.movieId")
    @Mapping(target = "movieReleaseId", source = "id.movieReleaseId")
    MovieReleaseResponse toResponse(MovieRelease movieRelease);

    List<MovieReleaseResponse> toResponseList(List<MovieRelease> movieReleases);
}
