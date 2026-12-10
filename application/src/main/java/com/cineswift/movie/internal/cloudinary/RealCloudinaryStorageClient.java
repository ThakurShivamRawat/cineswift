package com.cineswift.movie.internal.cloudinary;

import com.cineswift.common.exception.UpstreamServiceException;
import com.cloudinary.Cloudinary;
import com.cloudinary.Transformation;
import com.cloudinary.utils.ObjectUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.util.HashMap;
import java.util.Map;

@RequiredArgsConstructor
@Slf4j
public class RealCloudinaryStorageClient implements CloudinaryStorageClient {

    private final Cloudinary cloudinary;

    @Override
    public boolean isEnabled() {
        return true;
    }

    @Override
    public CloudinaryUploadResult uploadImage(byte[] imageBytes, String folder, String publicId) {
        try {
            Map<String, Object> params = new HashMap<>();
            params.put("resource_type", "image");
            params.put("overwrite", false);
            if (folder != null && !folder.isBlank()) {
                params.put("folder", folder);
            }
            if (publicId != null && !publicId.isBlank()) {
                params.put("public_id", publicId);
            }

            Map<?, ?> uploadResult = cloudinary.uploader().upload(imageBytes, params);

            String returnedPublicId = (String) uploadResult.get("public_id");
            String assetId = (String) uploadResult.get("asset_id");
            String secureUrl = (String) uploadResult.get("secure_url");
            String format = (String) uploadResult.get("format");
            int width = uploadResult.get("width") instanceof Number n ? n.intValue() : 0;
            int height = uploadResult.get("height") instanceof Number n ? n.intValue() : 0;
            long bytes = uploadResult.get("bytes") instanceof Number n ? n.longValue() : imageBytes.length;

            String deliveryUrl = null;
            try {
                deliveryUrl = cloudinary.url()
                        .transformation(new Transformation<>().fetchFormat("auto").quality("auto").width(600).crop("limit"))
                        .secure(true)
                        .generate(returnedPublicId);
            } catch (Exception e) {
                log.warn("Failed to generate transformed delivery URL for publicId: {}. Falling back to secureUrl: {}",
                        returnedPublicId, e.getMessage());
            }

            if (deliveryUrl == null || deliveryUrl.isBlank()) {
                deliveryUrl = secureUrl;
            }

            return new CloudinaryUploadResult(
                    returnedPublicId,
                    assetId,
                    secureUrl,
                    deliveryUrl,
                    format,
                    width,
                    height,
                    bytes
            );
        } catch (Exception ex) {
            log.error("Cloudinary upload failed: {}", ex.getMessage());
            throw new UpstreamServiceException("Cloudinary upload failed: " + ex.getMessage(), ex);
        }
    }

    @Override
    public void deleteImage(String publicId) {
        if (publicId == null || publicId.isBlank()) {
            return;
        }
        try {
            Map<?, ?> destroyResult = cloudinary.uploader().destroy(
                    publicId,
                    ObjectUtils.asMap("resource_type", "image", "invalidate", true)
            );
            String result = (String) destroyResult.get("result");
            if (!"ok".equalsIgnoreCase(result) && !"not found".equalsIgnoreCase(result)) {
                log.warn("Cloudinary asset deletion returned unexpected result: '{}' for publicId: {}", result, publicId);
            } else {
                log.info("Cloudinary asset deleted successfully (result: {}) for publicId: {}", result, publicId);
            }
        } catch (Exception ex) {
            log.error("Cloudinary deletion failed for publicId '{}': {}", publicId, ex.getMessage());
            throw new UpstreamServiceException("Cloudinary deletion failed: " + ex.getMessage(), ex);
        }
    }
}
