package com.cineswift.theatre.internal.repository;

public interface NearbyTheatreProjection {

    Long getTheatreId();
    String getTheatreName();
    Double getTheatreLatitude();
    Double getTheatreLongitude();
    String getTheatreStatus();
    String getAddressLine();
    String getLocality();
    String getCity();
    String getState();
    String getPincode();
    Double getDistanceKm();
}
