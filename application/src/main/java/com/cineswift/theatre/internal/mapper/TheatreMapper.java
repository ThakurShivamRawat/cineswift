package com.cineswift.theatre.internal.mapper;

import com.cineswift.theatre.api.dto.TheatreManagementResponse;
import com.cineswift.theatre.api.dto.TheatrePublicResponse;
import com.cineswift.theatre.internal.model.Theatre;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface TheatreMapper {

    TheatrePublicResponse toPublicResponse(Theatre theatre);

    TheatreManagementResponse toManagementResponse(Theatre theatre);

    List<TheatrePublicResponse> toPublicResponseList(List<Theatre> theatres);

    List<TheatreManagementResponse> toManagementResponseList(List<Theatre> theatres);
}
