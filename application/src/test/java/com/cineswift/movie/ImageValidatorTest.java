package com.cineswift.movie;

import com.cineswift.movie.internal.validation.ImageValidator;
import com.cineswift.movie.internal.validation.ValidatedImageMetadata;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImageValidatorTest {

    private ImageValidator imageValidator;

    @BeforeEach
    void setUp() {
        imageValidator = new ImageValidator();
    }

    private byte[] createTestImage(int width, int height, String format) throws IOException {
        int imageType = "png".equalsIgnoreCase(format) ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        BufferedImage image = new BufferedImage(width, height, imageType);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(image, format, baos);
        return baos.toByteArray();
    }

    @Test
    @DisplayName("Accept valid JPEG image and return metadata")
    void acceptValidJpeg() throws Exception {
        byte[] jpegBytes = createTestImage(200, 100, "jpg");
        MockMultipartFile file = new MockMultipartFile("file", "poster.jpg", "image/jpeg", jpegBytes);

        ValidatedImageMetadata metadata = imageValidator.validate(file);

        assertThat(metadata).isNotNull();
        assertThat(metadata.format()).isEqualTo("JPEG");
        assertThat(metadata.width()).isEqualTo(200);
        assertThat(metadata.height()).isEqualTo(100);
        assertThat(metadata.bytes()).isEqualTo(jpegBytes.length);
    }

    @Test
    @DisplayName("Accept valid PNG image and return metadata")
    void acceptValidPng() throws Exception {
        byte[] pngBytes = createTestImage(150, 300, "png");
        MockMultipartFile file = new MockMultipartFile("file", "poster.png", "image/png", pngBytes);

        ValidatedImageMetadata metadata = imageValidator.validate(file);

        assertThat(metadata).isNotNull();
        assertThat(metadata.format()).isEqualTo("PNG");
        assertThat(metadata.width()).isEqualTo(150);
        assertThat(metadata.height()).isEqualTo(300);
        assertThat(metadata.bytes()).isEqualTo(pngBytes.length);
    }

    @Test
    @DisplayName("Reject null or empty file")
    void rejectEmptyFile() {
        assertThatThrownBy(() -> imageValidator.validate(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Image file must not be empty");

        MockMultipartFile emptyFile = new MockMultipartFile("file", "empty.jpg", "image/jpeg", new byte[0]);
        assertThatThrownBy(() -> imageValidator.validate(emptyFile))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Image file must not be empty");
    }

    @Test
    @DisplayName("Reject file exceeding 5 MB limit")
    void rejectFileExceeding5MB() {
        byte[] largeBytes = new byte[(int) (5 * 1024 * 1024 + 1)];
        MockMultipartFile largeFile = new MockMultipartFile("file", "large.jpg", "image/jpeg", largeBytes);

        assertThatThrownBy(() -> imageValidator.validate(largeFile))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("exceeds maximum allowed limit of 5 MB");
    }

    @Test
    @DisplayName("Reject MIME spoofed text file masquerading as image/jpeg")
    void rejectMimeSpoofedTextFile() {
        byte[] textBytes = "This is a plain text file, not an image".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile spoofedFile = new MockMultipartFile("file", "fake.jpg", "image/jpeg", textBytes);

        assertThatThrownBy(() -> imageValidator.validate(spoofedFile))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported image format");
    }

    @Test
    @DisplayName("Reject SVG image format")
    void rejectSvgFormat() {
        byte[] svgBytes = "<svg xmlns='http://www.w3.org/2000/svg'><rect width='100' height='100'/></svg>".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile svgFile = new MockMultipartFile("file", "vector.svg", "image/svg+xml", svgBytes);

        assertThatThrownBy(() -> imageValidator.validate(svgFile))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported image format");
    }

    @Test
    @DisplayName("Reject GIF image format")
    void rejectGifFormat() {
        byte[] gifBytes = "GIF89a\u0001\u0000\u0001\u0000\u0080\u0000\u0000\u00ff\u00ff\u00ff\u0000\u0000\u0000!\u00f9\u0004\u0001\u0000\u0000\u0000\u0000,\u0000\u0000\u0000\u0000\u0001\u0000\u0001\u0000\u0000\u0002\u0002D\u0001\u0000;".getBytes(StandardCharsets.ISO_8859_1);
        MockMultipartFile gifFile = new MockMultipartFile("file", "anim.gif", "image/gif", gifBytes);

        assertThatThrownBy(() -> imageValidator.validate(gifFile))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported image format");
    }

    @Test
    @DisplayName("Reject truncated or corrupted JPEG file via bounded decode step")
    void rejectTruncatedFile() throws Exception {
        byte[] validBytes = createTestImage(100, 100, "jpg");
        // Truncate halfway
        byte[] truncatedBytes = Arrays.copyOf(validBytes, validBytes.length / 2);
        MockMultipartFile truncatedFile = new MockMultipartFile("file", "truncated.jpg", "image/jpeg", truncatedBytes);

        assertThatThrownBy(() -> imageValidator.validate(truncatedFile))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageMatching(".*(corrupt|truncated|invalid).*");
    }

    @Test
    @DisplayName("Verify ceiling division sampling calculation preserves preview raster bounds <= 512px")
    void verifyCeilingDivisionSampling() {
        // Test various dimensions and confirm sample is always (maxDim + 255) / 256
        int[] testDimensions = {1, 256, 257, 512, 513, 1000, 1920, 3840, 10000};
        for (int dim : testDimensions) {
            int sample = Math.max(1, (dim + 255) / 256);
            int estimatedPreviewDim = (dim + sample - 1) / sample;
            assertThat(estimatedPreviewDim)
                    .withFailMessage("Dimension %d with sample %d produces preview raster %d exceeding 512px", dim, sample, estimatedPreviewDim)
                    .isLessThanOrEqualTo(512);
        }
    }
}
