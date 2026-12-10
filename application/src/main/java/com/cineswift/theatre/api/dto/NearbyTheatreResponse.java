package com.cineswift.theatre.api.dto;

import com.cineswift.theatre.api.model.TheatreStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class NearbyTheatreResponse {

    private Long theatreId;
    private String theatreName;
    private Double theatreLatitude;
    private Double theatreLongitude;
    private TheatreStatus theatreStatus;
    private String addressLine;
    private String locality;
    private String city;
    private String state;
    private String pincode;
    private Double distanceKm;
}
