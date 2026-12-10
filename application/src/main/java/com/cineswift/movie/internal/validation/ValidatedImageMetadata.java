package com.cineswift.movie.internal.validation;

public record ValidatedImageMetadata(
        String format,
        int width,
        int height,
        long bytes
) {}
