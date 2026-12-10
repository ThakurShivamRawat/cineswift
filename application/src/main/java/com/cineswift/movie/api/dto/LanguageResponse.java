package com.cineswift.movie.api.dto;

import com.cineswift.movie.api.model.LanguageStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode
public class LanguageResponse {

    private Long languageId;
    private String languageName;
    private LanguageStatus languageStatus;
}
