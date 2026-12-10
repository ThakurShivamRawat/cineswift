package com.cineswift.movie.api.dto;

import com.cineswift.movie.api.model.ProjectionStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode
public class ProjectionResponse {

    private Long projectionId;
    private String projectionName;
    private ProjectionStatus projectionStatus;
    private Instant createdAt;
    private Instant updatedAt;
}
