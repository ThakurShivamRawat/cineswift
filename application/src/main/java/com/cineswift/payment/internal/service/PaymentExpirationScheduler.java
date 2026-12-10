package com.cineswift.payment.internal.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class PaymentExpirationScheduler {

    private final PaymentExpirationService paymentExpirationService;

    @Scheduled(fixedDelayString = "${cineswift.booking.expiration-poll-interval-ms:5000}")
    public void scheduleExpiration() {
        try {
            int expired = paymentExpirationService.expirePendingBookingsBatch(50);
            if (expired > 0) {
                log.info("Expiration scheduler processed {} expired bookings", expired);
            }
        } catch (Exception e) {
            log.error("Error during scheduled booking expiration", e);
        }
    }
}

