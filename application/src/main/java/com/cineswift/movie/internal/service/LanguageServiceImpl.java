package com.cineswift.movie.internal.service;

import com.cineswift.common.util.DatabaseConstraintUtils;
import com.cineswift.movie.api.dto.CreateLanguageRequest;
import com.cineswift.movie.api.dto.LanguageResponse;
import com.cineswift.movie.api.dto.UpdateLanguageRequest;
import com.cineswift.movie.api.exception.DuplicateLanguageException;
import com.cineswift.movie.api.exception.LanguageDependencyConflictException;
import com.cineswift.movie.api.exception.LanguageNotFoundException;
import com.cineswift.movie.api.model.LanguageStatus;
import com.cineswift.movie.api.service.LanguageService;
import com.cineswift.movie.internal.mapper.LanguageMapper;
import com.cineswift.movie.internal.model.Language;
import com.cineswift.movie.internal.repository.LanguageRepository;
import com.cineswift.movie.internal.repository.MovieReleaseRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class LanguageServiceImpl implements LanguageService {

    private final LanguageRepository languageRepository;
    private final MovieReleaseRepository movieReleaseRepository;
    private final LanguageMapper languageMapper;

    @Override
    @Transactional
    public LanguageResponse createLanguage(CreateLanguageRequest request) {
        String name = request.getLanguageName().trim();
        if (languageRepository.existsByNormalizedName(name)) {
            throw new DuplicateLanguageException(name);
        }

        Language language = Language.builder()
                .languageName(name)
                .languageStatus(LanguageStatus.ACTIVE)
                .build();

        try {
            Language saved = languageRepository.saveAndFlush(language);
            log.info("Created language id: {}, name: {}", saved.getLanguageId(), saved.getLanguageName());
            return languageMapper.toResponse(saved);
        } catch (DataIntegrityViolationException ex) {
            if (DatabaseConstraintUtils.isConstraintViolation(ex, "uk_languages_normalized_name", "language_name", "uk7frcoader3e973dr2c7x3i3k8")) {
                throw new DuplicateLanguageException(name);
            }
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public LanguageResponse getLanguageById(Long languageId) {
        return getLanguageById(languageId, false);
    }

    @Override
    @Transactional(readOnly = true)
    public LanguageResponse getLanguageById(Long languageId, boolean isAdmin) {
        Language language = languageRepository.findById(languageId)
                .orElseThrow(() -> new LanguageNotFoundException(languageId));
        if (!isAdmin && language.getLanguageStatus() == LanguageStatus.INACTIVE) {
            throw new LanguageNotFoundException(languageId);
        }
        return languageMapper.toResponse(language);
    }

    @Override
    @Transactional(readOnly = true)
    public List<LanguageResponse> getAllLanguages() {
        return getAllLanguages(false);
    }

    @Override
    @Transactional(readOnly = true)
    public List<LanguageResponse> getAllLanguages(boolean isAdmin) {
        List<Language> languages = isAdmin
                ? languageRepository.findAllOrdered()
                : languageRepository.findByLanguageStatusOrdered(LanguageStatus.ACTIVE);
        return languageMapper.toResponseList(languages);
    }

    @Override
    @Transactional
    public LanguageResponse updateLanguage(Long languageId, UpdateLanguageRequest request) {
        Language language = languageRepository.findById(languageId)
                .orElseThrow(() -> new LanguageNotFoundException(languageId));

        String name = request.getLanguageName().trim();
        if (languageRepository.existsByNormalizedNameAndLanguageIdNot(name, languageId)) {
            throw new DuplicateLanguageException(name);
        }

        language.setLanguageName(name);
        try {
            Language updated = languageRepository.saveAndFlush(language);
            log.info("Updated language id: {}, name: {}", updated.getLanguageId(), updated.getLanguageName());
            return languageMapper.toResponse(updated);
        } catch (DataIntegrityViolationException ex) {
            if (DatabaseConstraintUtils.isConstraintViolation(ex, "uk_languages_normalized_name", "language_name", "uk7frcoader3e973dr2c7x3i3k8")) {
                throw new DuplicateLanguageException(name);
            }
            throw ex;
        }
    }

    @Override
    @Transactional
    public void deactivateLanguage(Long languageId) {
        Language language = languageRepository.findById(languageId)
                .orElseThrow(() -> new LanguageNotFoundException(languageId));

        if (language.getLanguageStatus() != LanguageStatus.INACTIVE) {
            language.setLanguageStatus(LanguageStatus.INACTIVE);
            languageRepository.saveAndFlush(language);
            log.info("Deactivated language id: {}", languageId);
        } else {
            log.info("Language id: {} is already INACTIVE, no-op", languageId);
        }
    }

    @Override
    @Transactional
    public LanguageResponse reactivateLanguage(Long languageId) {
        Language language = languageRepository.findById(languageId)
                .orElseThrow(() -> new LanguageNotFoundException(languageId));

        if (language.getLanguageStatus() != LanguageStatus.ACTIVE) {
            language.setLanguageStatus(LanguageStatus.ACTIVE);
            language = languageRepository.saveAndFlush(language);
            log.info("Reactivated language id: {}", languageId);
        } else {
            log.info("Language id: {} is already ACTIVE, returning current entity", languageId);
        }
        return languageMapper.toResponse(language);
    }

    @Override
    @Transactional
    public void deleteLanguage(Long languageId) {
        Language language = languageRepository.findById(languageId)
                .orElseThrow(() -> new LanguageNotFoundException(languageId));

        if (movieReleaseRepository.existsByLanguageLanguageId(languageId)) {
            throw new LanguageDependencyConflictException(languageId);
        }

        try {
            languageRepository.delete(language);
            languageRepository.flush();
            log.info("Deleted language id: {}", languageId);
        } catch (DataIntegrityViolationException ex) {
            if (DatabaseConstraintUtils.isConstraintViolation(ex, "fk_movie_releases_language", "movie_releases")) {
                throw new LanguageDependencyConflictException(languageId);
            }
            throw ex;
        }
    }
}
