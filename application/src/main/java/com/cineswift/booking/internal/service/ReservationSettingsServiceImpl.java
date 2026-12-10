package com.cineswift.booking.internal.service;

import com.cineswift.booking.api.dto.settings.ReservationSettingsResponse;
import com.cineswift.booking.api.dto.settings.UpdateReservationSettingsRequest;
import com.cineswift.booking.api.service.ReservationSettingsService;
import com.cineswift.booking.internal.entity.ReservationSettings;
import com.cineswift.booking.internal.repository.ReservationSettingsRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

@Service
@RequiredArgsConstructor
@Slf4j
public class ReservationSettingsServiceImpl implements ReservationSettingsService {

    private final ReservationSettingsRepository reservationSettingsRepository;
    private final Clock clock;

    private Clock effectiveClock() {
        return clock != null ? clock : Clock.system(ZoneId.of("Asia/Kolkata"));
    }

    @Override
    @Transactional(readOnly = true)
    public int getHoldDurationSeconds() {
        return reservationSettingsRepository.findById(ReservationSettings.SINGLETON_ID)
                .map(ReservationSettings::getHoldDurationSeconds)
                .orElseThrow(() -> new IllegalStateException("Reservation settings singleton record (id=1) is missing from database"));
    }

    @Override
    @Transactional(readOnly = true)
    public int getPaymentDeadlineSeconds() {
        return reservationSettingsRepository.findById(ReservationSettings.SINGLETON_ID)
                .map(ReservationSettings::getPaymentDeadlineSeconds)
                .orElseThrow(() -> new IllegalStateException("Reservation settings singleton record (id=1) is missing from database"));
    }

    @Override
    @Transactional(readOnly = true)
    public ReservationSettingsResponse getSettings() {
        ReservationSettings settings = reservationSettingsRepository.findById(ReservationSettings.SINGLETON_ID)
                .orElseThrow(() -> new IllegalStateException("Reservation settings singleton record (id=1) is missing from database"));
        return toResponse(settings);
    }

    @Override
    @Transactional
    public ReservationSettingsResponse updateSettings(UpdateReservationSettingsRequest request, Long adminUserId) {
        if (request == null) {
            throw new IllegalArgumentException("Update reservation settings request must not be null");
        }
        if (request.getHoldDurationSeconds() == null || request.getHoldDurationSeconds() <= 0) {
            throw new IllegalArgumentException("Hold duration must be a positive integer");
        }
        if (request.getPaymentDeadlineSeconds() == null || request.getPaymentDeadlineSeconds() <= 0) {
            throw new IllegalArgumentException("Payment deadline must be a positive integer");
        }

        ReservationSettings settings = reservationSettingsRepository.findByIdForUpdate(ReservationSettings.SINGLETON_ID)
                .orElseThrow(() -> new IllegalStateException("Reservation settings singleton record (id=1) is missing from database"));

        settings.setHoldDurationSeconds(request.getHoldDurationSeconds());
        settings.setPaymentDeadlineSeconds(request.getPaymentDeadlineSeconds());
        settings.setUpdatedAt(Instant.now(effectiveClock()));
        settings.setUpdatedByUserId(adminUserId);

        ReservationSettings saved = reservationSettingsRepository.save(settings);
        log.info("Admin {} updated reservation settings: holdDuration={}s, paymentDeadline={}s",
                adminUserId, saved.getHoldDurationSeconds(), saved.getPaymentDeadlineSeconds());
        return toResponse(saved);
    }

    private ReservationSettingsResponse toResponse(ReservationSettings settings) {
        return ReservationSettingsResponse.builder()
                .holdDurationSeconds(settings.getHoldDurationSeconds())
                .paymentDeadlineSeconds(settings.getPaymentDeadlineSeconds())
                .updatedAt(settings.getUpdatedAt())
                .updatedByUserId(settings.getUpdatedByUserId())
                .build();
    }
}
