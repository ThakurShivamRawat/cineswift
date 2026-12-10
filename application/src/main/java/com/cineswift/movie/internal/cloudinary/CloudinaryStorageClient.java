package com.cineswift.movie.internal.cloudinary;

public interface CloudinaryStorageClient {
    boolean isEnabled();
    CloudinaryUploadResult uploadImage(byte[] imageBytes, String folder, String publicId);
    void deleteImage(String publicId);
}
