package com.cineswift.show.internal.mapper;

import com.cineswift.show.api.dto.ShowResponse;
import com.cineswift.show.internal.model.Show;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface ShowMapper {

    ShowResponse toResponse(Show show);

    List<ShowResponse> toResponseList(List<Show> shows);
}
