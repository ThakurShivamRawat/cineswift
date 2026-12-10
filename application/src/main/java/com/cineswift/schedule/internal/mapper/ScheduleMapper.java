package com.cineswift.schedule.internal.mapper;

import com.cineswift.schedule.api.dto.ScheduleMovieReleaseReference;
import com.cineswift.schedule.api.dto.ScheduleResponse;
import com.cineswift.schedule.internal.model.Schedule;
import com.cineswift.schedule.internal.model.ScheduleMovieRelease;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Mapper(componentModel = "spring")
public interface ScheduleMapper {

    @Mapping(target = "movieReleases", source = "movieReleases", qualifiedByName = "mapMovieReleases")
    ScheduleResponse toResponse(Schedule schedule);

    List<ScheduleResponse> toResponseList(List<Schedule> schedules);

    @Named("mapMovieReleases")
    default Set<ScheduleMovieReleaseReference> mapMovieReleases(Set<ScheduleMovieRelease> releases) {
        if (releases == null) {
            return Collections.emptySet();
        }
        return releases.stream()
                .map(this::toReference)
                .collect(Collectors.toSet());
    }

    default ScheduleMovieReleaseReference toReference(ScheduleMovieRelease release) {
        if (release == null || release.getId() == null) {
            return null;
        }
        return new ScheduleMovieReleaseReference(release.getId().getMovieId(), release.getId().getMovieReleaseId());
    }

    default List<ScheduleMovieReleaseReference> toReferenceList(List<ScheduleMovieRelease> releases) {
        if (releases == null) {
            return Collections.emptyList();
        }
        return releases.stream()
                .map(this::toReference)
                .toList();
    }
}
