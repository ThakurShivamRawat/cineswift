package com.cineswift.movie.api.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AdminMoviePosterResponse {
    private Long posterId;
    private String posterUrl;
    private String format;
    private Integer width;
    private Integer height;
    private Long bytes;
    private String storageProvider;
    private Instant createdAt;
}
