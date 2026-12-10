package com.cineswift.theatre.api.dto;

import com.cineswift.theatre.api.model.SectionStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.time.Instant;

@Getter
@AllArgsConstructor
@Builder
public class SectionResponse {

    private Long sectionId;
    private Long auditoriumId;
    private String sectionName;
    private SectionStatus sectionStatus;
    private Instant createdAt;
    private Instant updatedAt;
}
