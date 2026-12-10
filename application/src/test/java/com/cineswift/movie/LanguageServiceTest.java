package com.cineswift.movie;

import com.cineswift.movie.api.dto.CreateLanguageRequest;
import com.cineswift.movie.api.dto.LanguageResponse;
import com.cineswift.movie.api.dto.UpdateLanguageRequest;
import com.cineswift.movie.api.exception.DuplicateLanguageException;
import com.cineswift.movie.api.exception.LanguageDependencyConflictException;
import com.cineswift.movie.api.exception.LanguageNotFoundException;
import com.cineswift.movie.api.model.LanguageStatus;
import com.cineswift.movie.internal.mapper.LanguageMapper;
import com.cineswift.movie.internal.model.Language;
import com.cineswift.movie.internal.repository.LanguageRepository;
import com.cineswift.movie.internal.repository.MovieReleaseRepository;
import com.cineswift.movie.internal.service.LanguageServiceImpl;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LanguageServiceTest {

    @Mock
    private LanguageRepository languageRepository;

    @Mock
    private MovieReleaseRepository movieReleaseRepository;

    @Mock
    private LanguageMapper languageMapper;

    @InjectMocks
    private LanguageServiceImpl languageService;

    @Test
    @DisplayName("createLanguage saves new language with ACTIVE status")
    void createLanguageSuccess() {
        CreateLanguageRequest req = CreateLanguageRequest.builder().languageName("  English  ").build();
        Language saved = Language.builder().languageId(1L).languageName("English").languageStatus(LanguageStatus.ACTIVE).build();
        LanguageResponse res = LanguageResponse.builder().languageId(1L).languageName("English").languageStatus(LanguageStatus.ACTIVE).build();

        when(languageRepository.existsByNormalizedName("English")).thenReturn(false);
        when(languageRepository.saveAndFlush(any(Language.class))).thenReturn(saved);
        when(languageMapper.toResponse(saved)).thenReturn(res);

        LanguageResponse actual = languageService.createLanguage(req);

        assertThat(actual.getLanguageName()).isEqualTo("English");
        assertThat(actual.getLanguageStatus()).isEqualTo(LanguageStatus.ACTIVE);
    }

    @Test
    @DisplayName("createLanguage throws DuplicateLanguageException when pre-check finds duplicate")
    void createLanguageDuplicatePreCheckThrows() {
        CreateLanguageRequest req = CreateLanguageRequest.builder().languageName("English").build();
        when(languageRepository.existsByNormalizedName("English")).thenReturn(true);

        assertThatThrownBy(() -> languageService.createLanguage(req))
                .isInstanceOf(DuplicateLanguageException.class);
    }

    @Test
    @DisplayName("createLanguage throws DuplicateLanguageException on unique constraint violation")
    void createLanguageDataIntegrityViolationThrows() {
        CreateLanguageRequest req = CreateLanguageRequest.builder().languageName("English").build();
        when(languageRepository.existsByNormalizedName("English")).thenReturn(false);
        when(languageRepository.saveAndFlush(any(Language.class)))
                .thenThrow(new DataIntegrityViolationException("violates unique constraint \"uk_languages_normalized_name\""));

        assertThatThrownBy(() -> languageService.createLanguage(req))
                .isInstanceOf(DuplicateLanguageException.class);
    }

    @Test
    @DisplayName("getLanguageById returns ACTIVE language for non-admin")
    void getLanguageByIdActiveForNonAdmin() {
        Language language = Language.builder().languageId(1L).languageName("French").languageStatus(LanguageStatus.ACTIVE).build();
        LanguageResponse res = LanguageResponse.builder().languageId(1L).languageName("French").languageStatus(LanguageStatus.ACTIVE).build();

        when(languageRepository.findById(1L)).thenReturn(Optional.of(language));
        when(languageMapper.toResponse(language)).thenReturn(res);

        LanguageResponse actual = languageService.getLanguageById(1L, false);
        assertThat(actual.getLanguageId()).isEqualTo(1L);
    }

    @Test
    @DisplayName("getLanguageById throws LanguageNotFoundException for INACTIVE language when caller is non-admin")
    void getLanguageByIdInactiveForNonAdminThrows() {
        Language language = Language.builder().languageId(1L).languageName("Latin").languageStatus(LanguageStatus.INACTIVE).build();
        when(languageRepository.findById(1L)).thenReturn(Optional.of(language));

        assertThatThrownBy(() -> languageService.getLanguageById(1L, false))
                .isInstanceOf(LanguageNotFoundException.class);
    }

    @Test
    @DisplayName("getLanguageById returns INACTIVE language when caller is admin")
    void getLanguageByIdInactiveForAdmin() {
        Language language = Language.builder().languageId(1L).languageName("Latin").languageStatus(LanguageStatus.INACTIVE).build();
        LanguageResponse res = LanguageResponse.builder().languageId(1L).languageName("Latin").languageStatus(LanguageStatus.INACTIVE).build();

        when(languageRepository.findById(1L)).thenReturn(Optional.of(language));
        when(languageMapper.toResponse(language)).thenReturn(res);

        LanguageResponse actual = languageService.getLanguageById(1L, true);
        assertThat(actual.getLanguageId()).isEqualTo(1L);
        assertThat(actual.getLanguageStatus()).isEqualTo(LanguageStatus.INACTIVE);
    }

    @Test
    @DisplayName("getAllLanguages returns only active languages for non-admin")
    void getAllLanguagesNonAdmin() {
        Language language = Language.builder().languageId(1L).languageName("Spanish").languageStatus(LanguageStatus.ACTIVE).build();
        LanguageResponse res = LanguageResponse.builder().languageId(1L).languageName("Spanish").languageStatus(LanguageStatus.ACTIVE).build();

        when(languageRepository.findByLanguageStatusOrdered(LanguageStatus.ACTIVE)).thenReturn(List.of(language));
        when(languageMapper.toResponseList(List.of(language))).thenReturn(List.of(res));

        List<LanguageResponse> actual = languageService.getAllLanguages(false);
        assertThat(actual).hasSize(1);
    }

    @Test
    @DisplayName("getAllLanguages returns all languages for admin")
    void getAllLanguagesAdmin() {
        Language active = Language.builder().languageId(1L).languageName("English").languageStatus(LanguageStatus.ACTIVE).build();
        Language inactive = Language.builder().languageId(2L).languageName("Latin").languageStatus(LanguageStatus.INACTIVE).build();
        List<Language> all = List.of(active, inactive);
        LanguageResponse res1 = LanguageResponse.builder().languageId(1L).languageName("English").languageStatus(LanguageStatus.ACTIVE).build();
        LanguageResponse res2 = LanguageResponse.builder().languageId(2L).languageName("Latin").languageStatus(LanguageStatus.INACTIVE).build();

        when(languageRepository.findAllOrdered()).thenReturn(all);
        when(languageMapper.toResponseList(all)).thenReturn(List.of(res1, res2));

        List<LanguageResponse> actual = languageService.getAllLanguages(true);
        assertThat(actual).hasSize(2);
    }

    @Test
    @DisplayName("updateLanguage succeeds and preserves status")
    void updateLanguageSuccess() {
        Language language = Language.builder().languageId(1L).languageName("Old Name").languageStatus(LanguageStatus.ACTIVE).build();
        Language updated = Language.builder().languageId(1L).languageName("New Name").languageStatus(LanguageStatus.ACTIVE).build();
        LanguageResponse res = LanguageResponse.builder().languageId(1L).languageName("New Name").languageStatus(LanguageStatus.ACTIVE).build();

        when(languageRepository.findById(1L)).thenReturn(Optional.of(language));
        when(languageRepository.existsByNormalizedNameAndLanguageIdNot("New Name", 1L)).thenReturn(false);
        when(languageRepository.saveAndFlush(language)).thenReturn(updated);
        when(languageMapper.toResponse(updated)).thenReturn(res);

        LanguageResponse actual = languageService.updateLanguage(1L, UpdateLanguageRequest.builder().languageName("  New Name  ").build());
        assertThat(actual.getLanguageName()).isEqualTo("New Name");
    }

    @Test
    @DisplayName("updateLanguage throws DuplicateLanguageException when target name is taken")
    void updateLanguageDuplicateThrows() {
        Language language = Language.builder().languageId(1L).languageName("Old Name").languageStatus(LanguageStatus.ACTIVE).build();
        when(languageRepository.findById(1L)).thenReturn(Optional.of(language));
        when(languageRepository.existsByNormalizedNameAndLanguageIdNot("Taken Name", 1L)).thenReturn(true);

        assertThatThrownBy(() -> languageService.updateLanguage(1L, UpdateLanguageRequest.builder().languageName("Taken Name").build()))
                .isInstanceOf(DuplicateLanguageException.class);
    }

    @Test
    @DisplayName("deactivateLanguage transitions ACTIVE language to INACTIVE")
    void deactivateLanguageSuccess() {
        Language language = Language.builder().languageId(1L).languageName("German").languageStatus(LanguageStatus.ACTIVE).build();
        when(languageRepository.findById(1L)).thenReturn(Optional.of(language));

        languageService.deactivateLanguage(1L);

        assertThat(language.getLanguageStatus()).isEqualTo(LanguageStatus.INACTIVE);
        verify(languageRepository).saveAndFlush(language);
    }

    @Test
    @DisplayName("deactivateLanguage is idempotent when already INACTIVE")
    void deactivateLanguageIdempotent() {
        Language language = Language.builder().languageId(1L).languageName("German").languageStatus(LanguageStatus.INACTIVE).build();
        when(languageRepository.findById(1L)).thenReturn(Optional.of(language));

        languageService.deactivateLanguage(1L);

        verify(languageRepository, never()).saveAndFlush(language);
    }

    @Test
    @DisplayName("reactivateLanguage transitions INACTIVE language to ACTIVE")
    void reactivateLanguageSuccess() {
        Language language = Language.builder().languageId(1L).languageName("German").languageStatus(LanguageStatus.INACTIVE).build();
        Language saved = Language.builder().languageId(1L).languageName("German").languageStatus(LanguageStatus.ACTIVE).build();
        LanguageResponse res = LanguageResponse.builder().languageId(1L).languageName("German").languageStatus(LanguageStatus.ACTIVE).build();

        when(languageRepository.findById(1L)).thenReturn(Optional.of(language));
        when(languageRepository.saveAndFlush(language)).thenReturn(saved);
        when(languageMapper.toResponse(saved)).thenReturn(res);

        LanguageResponse actual = languageService.reactivateLanguage(1L);

        assertThat(actual.getLanguageStatus()).isEqualTo(LanguageStatus.ACTIVE);
        verify(languageRepository).saveAndFlush(language);
    }

    @Test
    @DisplayName("reactivateLanguage is idempotent when already ACTIVE")
    void reactivateLanguageIdempotent() {
        Language language = Language.builder().languageId(1L).languageName("German").languageStatus(LanguageStatus.ACTIVE).build();
        LanguageResponse res = LanguageResponse.builder().languageId(1L).languageName("German").languageStatus(LanguageStatus.ACTIVE).build();

        when(languageRepository.findById(1L)).thenReturn(Optional.of(language));
        when(languageMapper.toResponse(language)).thenReturn(res);

        LanguageResponse actual = languageService.reactivateLanguage(1L);

        assertThat(actual.getLanguageStatus()).isEqualTo(LanguageStatus.ACTIVE);
        verify(languageRepository, never()).saveAndFlush(language);
    }

    @Test
    @DisplayName("deleteLanguage succeeds when no releases reference the language")
    void deleteLanguageSuccess() {
        Language language = Language.builder().languageId(1L).build();
        when(languageRepository.findById(1L)).thenReturn(Optional.of(language));
        when(movieReleaseRepository.existsByLanguageLanguageId(1L)).thenReturn(false);

        languageService.deleteLanguage(1L);

        verify(languageRepository).delete(language);
        verify(languageRepository).flush();
    }

    @Test
    @DisplayName("deleteLanguage throws LanguageDependencyConflictException when releases reference it")
    void deleteLanguageConflictThrows() {
        Language lang = Language.builder().languageId(1L).build();
        when(languageRepository.findById(1L)).thenReturn(Optional.of(lang));
        when(movieReleaseRepository.existsByLanguageLanguageId(1L)).thenReturn(true);

        assertThatThrownBy(() -> languageService.deleteLanguage(1L))
                .isInstanceOf(LanguageDependencyConflictException.class);
    }
}
