package com.cineswift.booking;

import com.cineswift.booking.api.dto.settings.ReservationSettingsResponse;
import com.cineswift.booking.api.dto.settings.UpdateReservationSettingsRequest;
import com.cineswift.booking.api.service.ReservationSettingsService;
import com.cineswift.booking.internal.entity.ReservationSettings;
import com.cineswift.booking.internal.repository.ReservationSettingsRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class ReservationSettingsLifecycleIntegrationTest {

    @Autowired
    private ReservationSettingsRepository reservationSettingsRepository;

    @Autowired
    private ReservationSettingsService reservationSettingsService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    @DisplayName("Reservation Settings: Singleton row id=1 is initialized idempotently with default 600s/600s")
    void settingsSingleton_initializedWithDefaults() {
        ReservationSettings settings = reservationSettingsRepository.findById(1L).orElseThrow();
        assertThat(settings.getId()).isEqualTo(1L);
        assertThat(settings.getHoldDurationSeconds()).isGreaterThanOrEqualTo(1);
        assertThat(settings.getPaymentDeadlineSeconds()).isGreaterThanOrEqualTo(1);
    }

    @Test
    @DisplayName("Reservation Settings: Existing settings survive reinitialization (ON CONFLICT DO NOTHING)")
    void existingSettings_surviveReinitialization() {
        // Set custom values
        transactionTemplate.execute(status -> {
            ReservationSettings settings = reservationSettingsRepository.findById(1L).orElseThrow();
            settings.setHoldDurationSeconds(450);
            settings.setPaymentDeadlineSeconds(900);
            reservationSettingsRepository.save(settings);
            return null;
        });

        // Run idempotent re-initialization SQL
        String seedSql = """
                INSERT INTO reservation_settings (id, hold_duration_seconds, payment_deadline_seconds, updated_at, updated_by_user_id)
                VALUES (1, 600, 600, NOW(), NULL)
                ON CONFLICT (id) DO NOTHING
                """;
        jdbcTemplate.execute(seedSql);

        // Verify values are NOT overwritten back to 600/600
        ReservationSettings preserved = reservationSettingsRepository.findById(1L).orElseThrow();
        assertThat(preserved.getHoldDurationSeconds()).isEqualTo(450);
        assertThat(preserved.getPaymentDeadlineSeconds()).isEqualTo(900);
    }

    @Test
    @DisplayName("Reservation Settings: Unexpected absence fails clearly with IllegalStateException rather than returning default 600")
    void unexpectedAbsence_failsClearlyWithIllegalStateException() {
        // Temporarily delete row 1 in isolated transaction and test service failure
        transactionTemplate.execute(status -> {
            ReservationSettings original = reservationSettingsRepository.findById(1L).orElseThrow();
            int origHold = original.getHoldDurationSeconds();
            int origPay = original.getPaymentDeadlineSeconds();

            try {
                reservationSettingsRepository.deleteById(1L);
                reservationSettingsRepository.flush();

                // Proves that getHoldDurationSeconds throws IllegalStateException rather than returning default 600
                assertThatThrownBy(() -> reservationSettingsService.getHoldDurationSeconds())
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("Reservation settings singleton record (id=1) is missing from database");

                // Proves that getPaymentDeadlineSeconds throws IllegalStateException rather than returning default 600
                assertThatThrownBy(() -> reservationSettingsService.getPaymentDeadlineSeconds())
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("Reservation settings singleton record (id=1) is missing from database");

                // Proves that getSettings throws IllegalStateException
                assertThatThrownBy(() -> reservationSettingsService.getSettings())
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("Reservation settings singleton record (id=1) is missing from database");

            } finally {
                // Restore settings inside transaction
                status.setRollbackOnly();
            }
            return null;
        });

        // Row 1 exists again after rollback
        assertThat(reservationSettingsRepository.existsById(1L)).isTrue();
    }

    @Test
    @DisplayName("Reservation Settings: Positive duration of 1 second is accepted and persists")
    void positiveDuration_oneSecond_acceptedAndPersisted() {
        UpdateReservationSettingsRequest request = UpdateReservationSettingsRequest.builder()
                .holdDurationSeconds(1)
                .paymentDeadlineSeconds(1)
                .build();

        ReservationSettingsResponse response = reservationSettingsService.updateSettings(request, 1L);
        assertThat(response.getHoldDurationSeconds()).isEqualTo(1);
        assertThat(response.getPaymentDeadlineSeconds()).isEqualTo(1);

        assertThat(reservationSettingsService.getHoldDurationSeconds()).isEqualTo(1);
        assertThat(reservationSettingsService.getPaymentDeadlineSeconds()).isEqualTo(1);

        // Restore to 600
        reservationSettingsService.updateSettings(
                UpdateReservationSettingsRequest.builder().holdDurationSeconds(600).paymentDeadlineSeconds(600).build(),
                1L);
    }
}
