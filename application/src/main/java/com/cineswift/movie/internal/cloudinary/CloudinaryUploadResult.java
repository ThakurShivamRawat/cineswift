package com.cineswift.movie.internal.cloudinary;

public record CloudinaryUploadResult(
        String publicId,
        String assetId,
        String secureUrl,
        String deliveryUrl,
        String format,
        int width,
        int height,
        long bytes
) {}
