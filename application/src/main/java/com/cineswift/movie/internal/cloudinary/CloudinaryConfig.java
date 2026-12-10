package com.cineswift.movie.internal.cloudinary;

import com.cloudinary.Cloudinary;
import com.cloudinary.utils.ObjectUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@RequiredArgsConstructor
@Slf4j
public class CloudinaryConfig {

    private final CloudinaryProperties properties;

    @Bean
    public CloudinaryStorageClient cloudinaryStorageClient() {
        if (!properties.isEnabled()) {
            log.info("Cloudinary poster storage integration is disabled.");
            return new DisabledCloudinaryStorageClient();
        }

        if (properties.getCloudName() == null || properties.getCloudName().isBlank()
                || properties.getApiKey() == null || properties.getApiKey().isBlank()
                || properties.getApiSecret() == null || properties.getApiSecret().isBlank()) {
            throw new IllegalStateException("Cloudinary is enabled but cloud-name, api-key, or api-secret is missing or blank");
        }

        log.info("Cloudinary poster storage integration is enabled with cloud-name: {}", properties.getCloudName());
        Cloudinary cloudinary = new Cloudinary(ObjectUtils.asMap(
                "cloud_name", properties.getCloudName().trim(),
                "api_key", properties.getApiKey().trim(),
                "api_secret", properties.getApiSecret().trim(),
                "secure", true
        ));

        return new RealCloudinaryStorageClient(cloudinary);
    }
}
