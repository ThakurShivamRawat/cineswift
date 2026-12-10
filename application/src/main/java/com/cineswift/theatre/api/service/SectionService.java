package com.cineswift.theatre.api.service;

import com.cineswift.theatre.api.dto.CreateSectionRequest;
import com.cineswift.theatre.api.dto.SectionResponse;
import com.cineswift.theatre.api.dto.UpdateSectionRequest;

import java.util.List;

public interface SectionService {

    SectionResponse createSection(Long auditoriumId, CreateSectionRequest request, Long authenticatedUserId, boolean isAdmin);

    SectionResponse getSection(Long sectionId);

    List<SectionResponse> getSectionsByAuditorium(Long auditoriumId);

    SectionResponse updateSection(Long sectionId, UpdateSectionRequest request, Long authenticatedUserId, boolean isAdmin);

    void deactivateSection(Long sectionId, Long authenticatedUserId, boolean isAdmin);

    void deleteSection(Long sectionId, Long authenticatedUserId, boolean isAdmin);

    SectionResponse lockSectionForShare(Long sectionId);

    SectionResponse reactivateSection(Long sectionId, Long authenticatedUserId, boolean isAdmin);

    SectionResponse reactivateSection(Long sectionId, Long adminUserId);

    SectionResponse restoreSection(Long sectionId, Long authenticatedAdminId);
}
