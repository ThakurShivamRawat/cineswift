package com.cineswift.show;

import com.cineswift.show.api.dto.ShowResponse;
import com.cineswift.show.api.model.ShowStatus;
import com.cineswift.show.internal.mapper.ShowMapper;
import com.cineswift.show.internal.model.Show;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ShowMapperTest {

    private final ShowMapper showMapper = Mappers.getMapper(ShowMapper.class);

    @Test
    @DisplayName("ShowMapper maps Show entity to ShowResponse DTO")
    void mapsShowToResponse() {
        Instant now = Instant.now();
        LocalDate date = LocalDate.of(2026, 10, 16);
        LocalTime time = LocalTime.of(14, 30);

        Show show = Show.builder()
                .showId(301L)
                .scheduleId(100L)
                .movieId(5L)
                .movieReleaseId(1L)
                .auditoriumId(20L)
                .projectionId(2L)
                .showDate(date)
                .showStartTime(time)
                .showStatus(ShowStatus.SCHEDULED)
                .createdAt(now)
                .updatedAt(now)
                .build();

        ShowResponse response = showMapper.toResponse(show);

        assertThat(response).isNotNull();
        assertThat(response.getShowId()).isEqualTo(301L);
        assertThat(response.getScheduleId()).isEqualTo(100L);
        assertThat(response.getMovieId()).isEqualTo(5L);
        assertThat(response.getMovieReleaseId()).isEqualTo(1L);
        assertThat(response.getAuditoriumId()).isEqualTo(20L);
        assertThat(response.getProjectionId()).isEqualTo(2L);
        assertThat(response.getShowDate()).isEqualTo(date);
        assertThat(response.getShowStartTime()).isEqualTo(time);
        assertThat(response.getShowStatus()).isEqualTo(ShowStatus.SCHEDULED);
        assertThat(response.getCreatedAt()).isEqualTo(now);
        assertThat(response.getUpdatedAt()).isEqualTo(now);
    }

    @Test
    @DisplayName("ShowMapper maps list of Show entities to list of ShowResponse DTOs")
    void mapsShowListToResponseList() {
        Show show1 = Show.builder()
                .showId(1L)
                .scheduleId(10L)
                .movieId(2L)
                .movieReleaseId(3L)
                .auditoriumId(4L)
                .projectionId(5L)
                .showDate(LocalDate.of(2026, 10, 10))
                .showStartTime(LocalTime.of(10, 0))
                .showStatus(ShowStatus.SCHEDULED)
                .build();

        Show show2 = Show.builder()
                .showId(2L)
                .scheduleId(10L)
                .movieId(2L)
                .movieReleaseId(3L)
                .auditoriumId(4L)
                .projectionId(5L)
                .showDate(LocalDate.of(2026, 10, 10))
                .showStartTime(LocalTime.of(13, 0))
                .showStatus(ShowStatus.COMPLETED)
                .build();

        List<ShowResponse> list = showMapper.toResponseList(List.of(show1, show2));

        assertThat(list).hasSize(2);
        assertThat(list.get(0).getShowId()).isEqualTo(1L);
        assertThat(list.get(0).getShowStatus()).isEqualTo(ShowStatus.SCHEDULED);
        assertThat(list.get(1).getShowId()).isEqualTo(2L);
        assertThat(list.get(1).getShowStatus()).isEqualTo(ShowStatus.COMPLETED);
    }
}

