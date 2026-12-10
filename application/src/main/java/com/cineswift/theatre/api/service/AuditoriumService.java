package com.cineswift.theatre.api.service;

import com.cineswift.theatre.api.dto.AuditoriumResponse;
import com.cineswift.theatre.api.dto.CreateAuditoriumRequest;
import com.cineswift.theatre.api.dto.UpdateAuditoriumRequest;

import java.util.List;

public interface AuditoriumService {

    AuditoriumResponse createAuditorium(Long theatreId, CreateAuditoriumRequest request, Long authenticatedUserId, boolean isAdmin);

    AuditoriumResponse getAuditorium(Long auditoriumId);

    List<AuditoriumResponse> getAuditoriumsByTheatre(Long theatreId);

    AuditoriumResponse updateAuditorium(Long auditoriumId, UpdateAuditoriumRequest request, Long authenticatedUserId, boolean isAdmin);

    void deactivateAuditorium(Long auditoriumId, Long authenticatedUserId, boolean isAdmin);

    void deleteAuditorium(Long auditoriumId, Long authenticatedUserId, boolean isAdmin);

    AuditoriumResponse lockAuditoriumForScheduling(Long auditoriumId);

    AuditoriumResponse lockAuditoriumForShare(Long auditoriumId);

    AuditoriumResponse reactivateAuditorium(Long auditoriumId, Long authenticatedUserId, boolean isAdmin);

    AuditoriumResponse reactivateAuditorium(Long auditoriumId, Long adminUserId);

    AuditoriumResponse restoreAuditorium(Long auditoriumId, Long authenticatedAdminId);
}
