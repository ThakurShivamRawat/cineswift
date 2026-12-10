package com.cineswift.movie.internal.cloudinary;

import com.cineswift.common.exception.ServiceUnavailableException;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class DisabledCloudinaryStorageClient implements CloudinaryStorageClient {

    @Override
    public boolean isEnabled() {
        return false;
    }

    @Override
    public CloudinaryUploadResult uploadImage(byte[] imageBytes, String folder, String publicId) {
        throw new ServiceUnavailableException("Cloudinary poster storage integration is disabled");
    }

    @Override
    public void deleteImage(String publicId) {
        throw new ServiceUnavailableException("Cloudinary poster storage integration is disabled");
    }
}
