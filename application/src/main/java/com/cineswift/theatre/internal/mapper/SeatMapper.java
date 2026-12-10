package com.cineswift.theatre.internal.mapper;

import com.cineswift.theatre.api.dto.SeatResponse;
import com.cineswift.theatre.internal.model.Seat;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

@Mapper(componentModel = "spring")
public interface SeatMapper {

    @Mapping(target = "sectionId", source = "section.sectionId")
    SeatResponse toResponse(Seat seat);

    List<SeatResponse> toResponseList(List<Seat> seats);
}
