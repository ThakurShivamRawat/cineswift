package com.cineswift.theatre.api.dto;

import com.cineswift.theatre.api.model.TheatreStatus;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;

@Getter
public class UpdateTheatreRequest {

    @NotBlank(message = "Theatre name is required")
    private String theatreName;

    @NotNull(message = "Theatre latitude is required")
    @DecimalMin(value = "-90.0", message = "Latitude must be between -90 and 90")
    @DecimalMax(value = "90.0", message = "Latitude must be between -90 and 90")
    private Double theatreLatitude;

    @NotNull(message = "Theatre longitude is required")
    @DecimalMin(value = "-180.0", message = "Longitude must be between -180 and 180")
    @DecimalMax(value = "180.0", message = "Longitude must be between -180 and 180")
    private Double theatreLongitude;

    @NotBlank(message = "State is required")
    private String state;

    @NotBlank(message = "Address line is required")
    private String addressLine;

    @NotBlank(message = "Locality is required")
    private String locality;

    @NotBlank(message = "Pincode is required")
    private String pincode;

    @NotBlank(message = "City is required")
    private String city;

    private TheatreStatus theatreStatus;

    private Long ownerUserId;

    public UpdateTheatreRequest(
            String theatreName,
            Double theatreLatitude,
            Double theatreLongitude,
            String state,
            String addressLine,
            String locality,
            String pincode,
            String city,
            TheatreStatus theatreStatus
    ) {
        this(theatreName, theatreLatitude, theatreLongitude, state, addressLine, locality, pincode, city, theatreStatus, null);
    }

    @JsonCreator
    public UpdateTheatreRequest(
            @JsonProperty("theatreName") String theatreName,
            @JsonProperty("theatreLatitude") Double theatreLatitude,
            @JsonProperty("theatreLongitude") Double theatreLongitude,
            @JsonProperty("state") String state,
            @JsonProperty("addressLine") String addressLine,
            @JsonProperty("locality") String locality,
            @JsonProperty("pincode") String pincode,
            @JsonProperty("city") String city,
            @JsonProperty("theatreStatus") TheatreStatus theatreStatus,
            @JsonProperty("ownerUserId") Long ownerUserId
    ) {
        this.theatreName = theatreName != null ? theatreName.trim() : null;
        this.theatreLatitude = theatreLatitude;
        this.theatreLongitude = theatreLongitude;
        this.state = state != null ? state.trim() : null;
        this.addressLine = addressLine != null ? addressLine.trim() : null;
        this.locality = locality != null ? locality.trim() : null;
        this.pincode = pincode != null ? pincode.trim() : null;
        this.city = city != null ? city.trim() : null;
        this.theatreStatus = theatreStatus;
        this.ownerUserId = ownerUserId;
    }
}
