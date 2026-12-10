package com.cineswift.schedule.internal.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;

@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class ScheduleMovieReleaseId implements Serializable {

    @Column(name = "schedule_id")
    private Long scheduleId;

    @Column(name = "movie_id")
    private Long movieId;

    @Column(name = "movie_release_id")
    private Long movieReleaseId;
}
