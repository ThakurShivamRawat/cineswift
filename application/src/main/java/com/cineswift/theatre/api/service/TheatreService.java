package com.cineswift.theatre.api.service;

import com.cineswift.theatre.api.dto.CreateTheatreRequest;
import com.cineswift.theatre.api.dto.TheatreManagementResponse;
import com.cineswift.theatre.api.dto.TheatrePublicResponse;
import com.cineswift.theatre.api.dto.UpdateTheatreRequest;

import java.util.List;

public interface TheatreService {

    TheatreManagementResponse createTheatre(CreateTheatreRequest request, Long authenticatedUserId, boolean isAdmin);

    TheatrePublicResponse getPublicTheatre(Long theatreId);

    TheatreManagementResponse getManagementTheatre(Long theatreId, Long authenticatedUserId, boolean isAdmin);

    List<TheatrePublicResponse> getAllActiveTheatres();

    List<String> getDistinctActiveCities();

    List<TheatrePublicResponse> searchTheatresPublic(String search, String city, String state, String locality, String pincode);

    List<TheatreManagementResponse> searchTheatresAdmin(String search, String city, String state, String locality, String pincode, com.cineswift.theatre.api.model.TheatreStatus status);

    List<TheatreManagementResponse> searchTheatresHost(Long hostUserId, String search, String city, String state, String locality, String pincode, com.cineswift.theatre.api.model.TheatreStatus status);

    com.cineswift.common.dto.PageResponse<com.cineswift.theatre.api.dto.NearbyTheatreResponse> getNearbyTheatres(double latitude, double longitude, double radiusKm, int page, int size);

    com.cineswift.theatre.api.dto.TheatreWeeklyScheduleResponse getTheatreWeeklySchedule(Long theatreId, java.time.LocalDate weekStartDate, boolean isAdmin);

    List<TheatreManagementResponse> getMyTheatres(Long authenticatedUserId);

    List<TheatreManagementResponse> getAllTheatresForAdmin();

    TheatreManagementResponse updateTheatre(Long theatreId, UpdateTheatreRequest request, Long authenticatedUserId, boolean isAdmin);

    void deactivateTheatre(Long theatreId, Long authenticatedUserId, boolean isAdmin);

    void deleteTheatre(Long theatreId, Long authenticatedUserId, boolean isAdmin);

    void deactivateAllTheatresForHost(Long hostUserId);

    TheatreManagementResponse reactivateTheatre(Long theatreId, Long authenticatedUserId, boolean isAdmin);

    TheatreManagementResponse reactivateTheatre(Long theatreId, Long adminUserId);

    TheatreManagementResponse restoreTheatre(Long theatreId, Long authenticatedAdminId);

    TheatreManagementResponse lockTheatreForShare(Long theatreId);

    TheatreManagementResponse lockTheatreForUpdate(Long theatreId);
}
