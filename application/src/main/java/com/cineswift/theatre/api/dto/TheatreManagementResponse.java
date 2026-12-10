package com.cineswift.theatre.api.dto;

import com.cineswift.theatre.api.model.TheatreStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.time.Instant;

@Getter
@AllArgsConstructor
@Builder
public class TheatreManagementResponse {

    private Long theatreId;
    private Long ownerUserId;
    private String theatreName;
    private Double theatreLatitude;
    private Double theatreLongitude;
    private TheatreStatus theatreStatus;
    private String state;
    private String addressLine;
    private String locality;
    private String pincode;
    private String city;
    private Instant createdAt;
    private Instant updatedAt;
}
