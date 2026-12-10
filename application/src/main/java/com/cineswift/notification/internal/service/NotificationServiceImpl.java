package com.cineswift.notification.internal.service;

import com.cineswift.notification.api.service.NotificationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class NotificationServiceImpl implements NotificationService {

    @Override
    public void sendBookingConfirmation(Long bookingId) {
        log.info("[NOTIFICATION] Booking confirmation notification recorded for booking: {}", bookingId);
    }

    @Override
    public void sendPaymentFailureNotification(Long bookingId, String reason) {
        log.info("[NOTIFICATION] Payment failure notification recorded for booking: {}, reason: {}", bookingId, reason);
    }

    @Override
    public void sendRefundNotification(Long paymentId, String amount) {
        log.info("[NOTIFICATION] Refund notification recorded for payment: {}, amount: {}", paymentId, amount);
    }

    @Override
    public void sendScheduleMaintenanceNotification(Long bookingId, Long scheduleId, String bookingReference) {
        log.info("[NOTIFICATION] Schedule maintenance notification event recorded for booking: {}, bookingRef: {}, schedule: {}",
                bookingId, bookingReference, scheduleId);
    }

    @Override
    public void sendShowCancellationNotification(
            Long bookingId,
            Long showId,
            String bookingReference,
            String reason,
            String paymentStatus,
            String refundStatus) {
        log.info("[NOTIFICATION] Show cancellation notification event recorded for booking: {}, bookingRef: {}, show: {}, paymentStatus: {}, refundStatus: {}, reason: {}",
                bookingId, bookingReference, showId, paymentStatus, refundStatus, reason);
    }

    @Override
    public void sendAdminBookingCancellationNotification(Long bookingId, String reason) {
        log.info("[NOTIFICATION] Admin booking cancellation recorded for booking: {}, reason: {}", bookingId, reason);
    }

    @Override
    public void sendBookingPaymentDeadlineExpiredNotification(Long bookingId) {
        log.info("[NOTIFICATION] Booking payment deadline expired notification recorded for booking: {}", bookingId);
    }
}

