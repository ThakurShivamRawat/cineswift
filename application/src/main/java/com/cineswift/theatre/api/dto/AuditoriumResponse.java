package com.cineswift.theatre.api.dto;

import com.cineswift.theatre.api.model.AuditoriumStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.time.Instant;

@Getter
@AllArgsConstructor
@Builder
public class AuditoriumResponse {

    private Long auditoriumId;
    private Long theatreId;
    private String auditoriumName;
    private AuditoriumStatus auditoriumStatus;
    private Integer rows;
    private Integer columns;
    private Instant createdAt;
    private Instant updatedAt;
}
