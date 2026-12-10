package com.cineswift.theatre.api.dto;

import com.cineswift.theatre.api.model.TheatreStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

@Getter
@AllArgsConstructor
@Builder
public class TheatrePublicResponse {

    private Long theatreId;
    private String theatreName;
    private Double theatreLatitude;
    private Double theatreLongitude;
    private TheatreStatus theatreStatus;
    private String state;
    private String addressLine;
    private String locality;
    private String pincode;
    private String city;
}
