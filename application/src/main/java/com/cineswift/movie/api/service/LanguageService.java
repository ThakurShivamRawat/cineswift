package com.cineswift.movie.api.service;

import com.cineswift.movie.api.dto.CreateLanguageRequest;
import com.cineswift.movie.api.dto.LanguageResponse;
import com.cineswift.movie.api.dto.UpdateLanguageRequest;

import java.util.List;

public interface LanguageService {

    LanguageResponse createLanguage(CreateLanguageRequest request);

    LanguageResponse getLanguageById(Long languageId);

    LanguageResponse getLanguageById(Long languageId, boolean isAdmin);

    List<LanguageResponse> getAllLanguages();

    List<LanguageResponse> getAllLanguages(boolean isAdmin);

    LanguageResponse updateLanguage(Long languageId, UpdateLanguageRequest request);

    void deactivateLanguage(Long languageId);

    LanguageResponse reactivateLanguage(Long languageId);

    void deleteLanguage(Long languageId);
}
