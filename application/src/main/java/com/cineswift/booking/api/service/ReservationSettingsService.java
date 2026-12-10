package com.cineswift.booking.api.service;

import com.cineswift.booking.api.dto.settings.ReservationSettingsResponse;
import com.cineswift.booking.api.dto.settings.UpdateReservationSettingsRequest;

public interface ReservationSettingsService {

    int getHoldDurationSeconds();

    int getPaymentDeadlineSeconds();

    ReservationSettingsResponse getSettings();

    ReservationSettingsResponse updateSettings(UpdateReservationSettingsRequest request, Long adminUserId);
}
