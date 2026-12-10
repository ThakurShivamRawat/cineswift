package com.cineswift.movie.internal.mapper;

import com.cineswift.movie.api.dto.LanguageResponse;
import com.cineswift.movie.internal.model.Language;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface LanguageMapper {

    LanguageResponse toResponse(Language language);

    List<LanguageResponse> toResponseList(List<Language> languages);
}
