package com.cineswift.schedule;

import com.cineswift.schedule.api.dto.ScheduleResponse;
import com.cineswift.schedule.api.model.ScheduleStatus;
import com.cineswift.schedule.internal.mapper.ScheduleMapper;
import com.cineswift.schedule.internal.model.Schedule;
import com.cineswift.schedule.internal.model.ScheduleMovieRelease;
import com.cineswift.schedule.internal.model.ScheduleMovieReleaseId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import java.time.LocalDate;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ScheduleMapperTest {

    private final ScheduleMapper scheduleMapper = Mappers.getMapper(ScheduleMapper.class);

    @Test
    @DisplayName("ScheduleMapper maps Schedule entity with releases to ScheduleResponse DTO")
    void mapsScheduleToResponse() {
        LocalDate friday = LocalDate.of(2026, 10, 9);
        LocalDate thursday = LocalDate.of(2026, 10, 15);
        LocalDate bookingStart = LocalDate.of(2026, 10, 5);

        Schedule schedule = Schedule.builder()
                .scheduleId(100L)
                .theatreId(10L)
                .fromDate(friday)
                .toDate(thursday)
                .bookingStartDate(bookingStart)
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build();

        ScheduleMovieRelease release = ScheduleMovieRelease.builder()
                .id(new ScheduleMovieReleaseId(100L, 5L, 1L))
                .schedule(schedule)
                .build();
        schedule.setMovieReleases(Set.of(release));

        ScheduleResponse response = scheduleMapper.toResponse(schedule);

        assertThat(response).isNotNull();
        assertThat(response.getScheduleId()).isEqualTo(100L);
        assertThat(response.getTheatreId()).isEqualTo(10L);
        assertThat(response.getFromDate()).isEqualTo(friday);
        assertThat(response.getToDate()).isEqualTo(thursday);
        assertThat(response.getScheduleStatus()).isEqualTo(ScheduleStatus.ACTIVE);
        assertThat(response.getMovieReleases()).hasSize(1);
    }
}
