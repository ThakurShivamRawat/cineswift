package com.cineswift.booking.internal.redis;

public final class BookingRedisKeys {

    private BookingRedisKeys() {}

    public static String inventoryCacheKey(Long showId) {
        return "cineswift:{show:" + showId + "}:inventory:v1";
    }

    public static String inventoryGenerationKey(Long showId) {
        return "cineswift:{show:" + showId + "}:inventory:gen";
    }
}

