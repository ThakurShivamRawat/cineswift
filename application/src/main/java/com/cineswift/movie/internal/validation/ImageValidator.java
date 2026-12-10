package com.cineswift.movie.internal.validation;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.Locale;

@Component
@Slf4j
public class ImageValidator {

    public static final long MAX_FILE_SIZE_BYTES = 5 * 1024 * 1024; // 5 MB
    public static final int MAX_DIMENSION = 10000; // 10,000 px
    public static final int MAX_PREVIEW_BOUND = 512; // 512 px

    public ValidatedImageMetadata validate(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Image file must not be empty");
        }

        long size = file.getSize();
        if (size > MAX_FILE_SIZE_BYTES) {
            throw new IllegalArgumentException("Image file size exceeds maximum allowed limit of 5 MB");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new IllegalArgumentException("Failed to read image file data", e);
        }

        if (bytes.length < 8) {
            throw new IllegalArgumentException("Image file is too small to contain valid image headers");
        }

        // Validate Magic Bytes
        String detectedFormat = detectFormatFromMagicBytes(bytes);
        if (detectedFormat == null) {
            throw new IllegalArgumentException("Unsupported image format. Only JPEG and PNG image files are allowed");
        }

        // Decode headers and perform ceiling-division bounded decode
        try (ByteArrayInputStream bais = new ByteArrayInputStream(bytes);
             ImageInputStream iis = ImageIO.createImageInputStream(bais)) {

            if (iis == null) {
                throw new IllegalArgumentException("Failed to initialize image input stream");
            }

            Iterator<ImageReader> readers = ImageIO.getImageReaders(iis);
            if (!readers.hasNext()) {
                throw new IllegalArgumentException("Failed to decode image metadata; invalid or corrupted image");
            }

            ImageReader reader = readers.next();
            try {
                reader.setInput(iis, false, false);
                String readerFormat = reader.getFormatName();
                if (readerFormat == null || (!readerFormat.equalsIgnoreCase("JPEG")
                        && !readerFormat.equalsIgnoreCase("JPG")
                        && !readerFormat.equalsIgnoreCase("PNG"))) {
                    throw new IllegalArgumentException("Unsupported image format. Only JPEG and PNG image files are allowed");
                }

                int width = reader.getWidth(0);
                int height = reader.getHeight(0);

                if (width <= 0 || height <= 0) {
                    throw new IllegalArgumentException("Image dimensions must be positive non-zero integers");
                }

                if (width > MAX_DIMENSION || height > MAX_DIMENSION) {
                    throw new IllegalArgumentException(String.format(
                            "Image dimensions (%dx%d) exceed maximum allowed limit of %dx%d pixels",
                            width, height, MAX_DIMENSION, MAX_DIMENSION));
                }

                // Ceiling-division bounded subsampling decode
                int maxDim = Math.max(width, height);
                int sample = Math.max(1, (maxDim + 255) / 256);

                ImageReadParam param = reader.getDefaultReadParam();
                param.setSourceSubsampling(sample, sample, 0, 0);

                BufferedImage preview = reader.read(0, param);
                if (preview == null || preview.getWidth() <= 0 || preview.getHeight() <= 0) {
                    throw new IllegalArgumentException("Failed to decode image data; file appears corrupt or truncated");
                }

                if (preview.getWidth() > MAX_PREVIEW_BOUND || preview.getHeight() > MAX_PREVIEW_BOUND) {
                    throw new IllegalArgumentException("Decoded preview raster exceeds safety bounds");
                }

                String normalizedFormat = detectedFormat.toUpperCase(Locale.ROOT);
                return new ValidatedImageMetadata(normalizedFormat, width, height, bytes.length);
            } finally {
                reader.dispose();
            }
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Image validation failed with exception: {}", e.getMessage());
            throw new IllegalArgumentException("Failed to decode image data; file appears corrupt or invalid", e);
        }
    }

    private String detectFormatFromMagicBytes(byte[] bytes) {
        // JPEG: FF D8 FF
        if ((bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            return "JPEG";
        }

        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if ((bytes[0] & 0xFF) == 0x89
                && (bytes[1] & 0xFF) == 0x50
                && (bytes[2] & 0xFF) == 0x4E
                && (bytes[3] & 0xFF) == 0x47
                && (bytes[4] & 0xFF) == 0x0D
                && (bytes[5] & 0xFF) == 0x0A
                && (bytes[6] & 0xFF) == 0x1A
                && (bytes[7] & 0xFF) == 0x0A) {
            return "PNG";
        }

        return null;
    }
}
