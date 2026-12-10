package com.cineswift.theatre.internal.mapper;

import com.cineswift.theatre.api.dto.AuditoriumResponse;
import com.cineswift.theatre.internal.model.Auditorium;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

@Mapper(componentModel = "spring")
public interface AuditoriumMapper {

    @Mapping(target = "theatreId", source = "theatre.theatreId")
    AuditoriumResponse toResponse(Auditorium auditorium);

    List<AuditoriumResponse> toResponseList(List<Auditorium> auditoriums);
}
