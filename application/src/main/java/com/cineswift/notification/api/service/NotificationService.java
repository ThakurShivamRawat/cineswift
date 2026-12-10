package com.cineswift.notification.api.service;

public interface NotificationService {

    void sendBookingConfirmation(Long bookingId);

    void sendPaymentFailureNotification(Long bookingId, String reason);

    void sendRefundNotification(Long paymentId, String amount);

    /**
     * Records a notification event when a schedule enters maintenance mode while confirmed bookings exist.
     * Note: current implementation records structured application log events only (no external email/SMS/push delivery).
     */
    void sendScheduleMaintenanceNotification(Long bookingId, Long scheduleId, String bookingReference);

    /**
     * Records a notification event when a show is cancelled directly or via schedule cancellation.
     * Note: current implementation records structured application log events only (no external email/SMS/push delivery).
     */
    void sendShowCancellationNotification(
            Long bookingId,
            Long showId,
            String bookingReference,
            String reason,
            String paymentStatus,
            String refundStatus);

    void sendAdminBookingCancellationNotification(Long bookingId, String reason);

    void sendBookingPaymentDeadlineExpiredNotification(Long bookingId);
}

