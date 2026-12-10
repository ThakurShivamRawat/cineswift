package com.cineswift.show.api;

import com.cineswift.show.api.dto.CancelShowRequest;
import com.cineswift.show.api.dto.CreateShowRequest;
import com.cineswift.show.api.dto.ShowResponse;
import com.cineswift.show.api.dto.UpdateShowRequest;
import com.cineswift.show.api.service.ShowService;
import com.cineswift.show.internal.coordinator.ShowScheduleCoordinator;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class ShowController {

    private final ShowService showService;
    private final ShowScheduleCoordinator showScheduleCoordinator;

    @PostMapping("/api/shows")
    public ResponseEntity<ShowResponse> createShowRoot(
            @Valid @RequestBody CreateShowRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(jwt.getClaimAsString("role"));
        ShowResponse response = showScheduleCoordinator.createShow(request, userId, isAdmin);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/api/schedules/{scheduleId}/shows")
    public ResponseEntity<ShowResponse> createShowScheduleScoped(
            @PathVariable Long scheduleId,
            @Valid @RequestBody CreateShowRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        if (request.getScheduleId() != null && !request.getScheduleId().equals(scheduleId)) {
            throw new IllegalArgumentException(String.format(
                    "Schedule ID in path (%d) does not match schedule ID in request body (%d)",
                    scheduleId, request.getScheduleId()));
        }

        CreateShowRequest resolvedRequest = CreateShowRequest.builder()
                .scheduleId(scheduleId)
                .movieId(request.getMovieId())
                .movieReleaseId(request.getMovieReleaseId())
                .auditoriumId(request.getAuditoriumId())
                .projectionId(request.getProjectionId())
                .showDate(request.getShowDate())
                .showStartTime(request.getShowStartTime())
                .build();

        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(jwt.getClaimAsString("role"));
        ShowResponse response = showScheduleCoordinator.createShow(resolvedRequest, userId, isAdmin);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/api/shows/{showId}")
    public ResponseEntity<ShowResponse> getShowById(@PathVariable Long showId) {
        ShowResponse response = showService.getShowById(showId);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/api/schedules/{scheduleId}/shows")
    public ResponseEntity<List<ShowResponse>> getShowsBySchedulePath(@PathVariable Long scheduleId) {
        List<ShowResponse> response = showService.getShowsBySchedule(scheduleId);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/api/shows")
    public ResponseEntity<List<ShowResponse>> getShowsByQuery(@RequestParam(required = false) Long scheduleId) {
        if (scheduleId == null) {
            throw new IllegalArgumentException("scheduleId query parameter is required");
        }
        List<ShowResponse> response = showService.getShowsBySchedule(scheduleId);
        return ResponseEntity.ok(response);
    }

    @PutMapping("/api/shows/{showId}")
    public ResponseEntity<ShowResponse> updateShow(
            @PathVariable Long showId,
            @Valid @RequestBody UpdateShowRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(jwt.getClaimAsString("role"));
        ShowResponse response = showScheduleCoordinator.updateShow(showId, request, userId, isAdmin);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/api/shows/{showId}/cancel")
    public ResponseEntity<ShowResponse> cancelShow(
            @PathVariable Long showId,
            @Valid @RequestBody CancelShowRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(jwt.getClaimAsString("role"));
        ShowResponse response = showService.cancelShow(showId, request.getCancellationReason(), userId, isAdmin);
        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/api/shows/{showId}")
    public ResponseEntity<Void> deleteShow(
            @PathVariable Long showId,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(jwt.getClaimAsString("role"));
        showService.deleteShow(showId, userId, isAdmin);
        return ResponseEntity.noContent().build();
    }
}
