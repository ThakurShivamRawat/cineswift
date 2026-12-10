package com.cineswift.schedule.api;

import com.cineswift.schedule.api.dto.AddMovieReleaseToScheduleRequest;
import com.cineswift.schedule.api.dto.CreateScheduleRequest;
import com.cineswift.schedule.api.dto.DeactivateScheduleRequest;
import com.cineswift.schedule.api.dto.ScheduleMovieReleaseReference;
import com.cineswift.schedule.api.dto.ScheduleResponse;
import com.cineswift.schedule.api.dto.UpdateScheduleRequest;
import com.cineswift.schedule.api.service.ScheduleService;
import com.cineswift.theatre.api.exception.TheatreAccessDeniedException;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/schedules")
@RequiredArgsConstructor
public class ScheduleController {

    private final ScheduleService scheduleService;

    @PostMapping
    public ResponseEntity<ScheduleResponse> createSchedule(
            @Valid @RequestBody CreateScheduleRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(jwt.getClaimAsString("role"));
        ScheduleResponse response = scheduleService.createSchedule(request, userId, isAdmin);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{scheduleId}")
    public ResponseEntity<ScheduleResponse> getScheduleById(@PathVariable Long scheduleId) {
        return ResponseEntity.ok(scheduleService.getVisibleScheduleById(scheduleId));
    }

    @GetMapping
    public ResponseEntity<List<ScheduleResponse>> getSchedulesByTheatreParam(@RequestParam(required = false) Long theatreId) {
        if (theatreId != null) {
            return ResponseEntity.ok(scheduleService.getSchedulesByTheatre(theatreId));
        }
        return ResponseEntity.ok(List.of());
    }

    @GetMapping("/theatre/{theatreId}")
    public ResponseEntity<List<ScheduleResponse>> getSchedulesByTheatrePath(@PathVariable Long theatreId) {
        return ResponseEntity.ok(scheduleService.getSchedulesByTheatre(theatreId));
    }

    @PutMapping("/{scheduleId}")
    public ResponseEntity<ScheduleResponse> updateSchedule(
            @PathVariable Long scheduleId,
            @Valid @RequestBody UpdateScheduleRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(jwt.getClaimAsString("role"));
        ScheduleResponse response = scheduleService.updateSchedule(scheduleId, request, userId, isAdmin);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{scheduleId}/publish")
    public ResponseEntity<ScheduleResponse> publishSchedule(
            @PathVariable Long scheduleId,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(jwt.getClaimAsString("role"));
        boolean isHost = "HOST".equals(jwt.getClaimAsString("role"));
        if (!isAdmin && !isHost) {
            throw new TheatreAccessDeniedException("Customers cannot publish schedules");
        }
        return ResponseEntity.ok(scheduleService.publishSchedule(scheduleId, userId, isAdmin));
    }

    @PostMapping("/{scheduleId}/deactivate")
    public ResponseEntity<ScheduleResponse> deactivateSchedule(
            @PathVariable Long scheduleId,
            @Valid @RequestBody DeactivateScheduleRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(jwt.getClaimAsString("role"));
        boolean isHost = "HOST".equals(jwt.getClaimAsString("role"));
        if (!isAdmin && !isHost) {
            throw new TheatreAccessDeniedException("Customers cannot deactivate schedules");
        }
        return ResponseEntity.ok(scheduleService.deactivateSchedule(scheduleId, request, userId, isAdmin));
    }

    @PostMapping("/{scheduleId}/reactivate")
    public ResponseEntity<ScheduleResponse> reactivateSchedule(
            @PathVariable Long scheduleId,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(jwt.getClaimAsString("role"));
        boolean isHost = "HOST".equals(jwt.getClaimAsString("role"));
        if (!isAdmin && !isHost) {
            throw new TheatreAccessDeniedException("Customers cannot reactivate schedules");
        }
        ScheduleResponse response = scheduleService.reactivateSchedule(scheduleId, userId, isAdmin);
        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{scheduleId}")
    public ResponseEntity<Void> deleteSchedule(
            @PathVariable Long scheduleId,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(jwt.getClaimAsString("role"));
        scheduleService.deleteSchedule(scheduleId, userId, isAdmin);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{scheduleId}/movie-releases")
    public ResponseEntity<List<ScheduleMovieReleaseReference>> getMovieReleasesForSchedule(
            @PathVariable Long scheduleId) {
        return ResponseEntity.ok(scheduleService.getVisibleMovieReleasesForSchedule(scheduleId));
    }

    @PostMapping("/{scheduleId}/movie-releases")
    public ResponseEntity<ScheduleMovieReleaseReference> addMovieReleaseToSchedule(
            @PathVariable Long scheduleId,
            @Valid @RequestBody AddMovieReleaseToScheduleRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(jwt.getClaimAsString("role"));
        ScheduleMovieReleaseReference response = scheduleService.addMovieReleaseToSchedule(
                scheduleId, request, userId, isAdmin);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @DeleteMapping("/{scheduleId}/movie-releases/{movieId}/{movieReleaseId}")
    public ResponseEntity<Void> removeMovieReleaseFromSchedule(
            @PathVariable Long scheduleId,
            @PathVariable Long movieId,
            @PathVariable Long movieReleaseId,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        boolean isAdmin = "ADMIN".equals(jwt.getClaimAsString("role"));
        scheduleService.removeMovieReleaseFromSchedule(scheduleId, movieId, movieReleaseId, userId, isAdmin);
        return ResponseEntity.noContent().build();
    }
}
