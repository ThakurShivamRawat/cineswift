package com.cineswift.theatre.internal.mapper;

import com.cineswift.theatre.api.dto.SectionResponse;
import com.cineswift.theatre.internal.model.Section;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

@Mapper(componentModel = "spring")
public interface SectionMapper {

    @Mapping(target = "auditoriumId", source = "auditorium.auditoriumId")
    SectionResponse toResponse(Section section);

    List<SectionResponse> toResponseList(List<Section> sections);
}
