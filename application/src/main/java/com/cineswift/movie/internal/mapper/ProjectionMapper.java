package com.cineswift.movie.internal.mapper;

import com.cineswift.movie.api.dto.ProjectionResponse;
import com.cineswift.movie.internal.model.Projection;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface ProjectionMapper {

    ProjectionResponse toResponse(Projection projection);

    List<ProjectionResponse> toResponseList(List<Projection> projections);
}
