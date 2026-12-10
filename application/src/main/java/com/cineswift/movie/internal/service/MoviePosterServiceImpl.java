package com.cineswift.movie.internal.service;

import com.cineswift.common.exception.ResourceNotFoundException;
import com.cineswift.common.exception.ServiceUnavailableException;
import com.cineswift.movie.api.dto.AdminMoviePosterResponse;
import com.cineswift.movie.api.service.MoviePosterService;
import com.cineswift.movie.internal.cloudinary.CloudinaryStorageClient;
import com.cineswift.movie.internal.cloudinary.CloudinaryUploadResult;
import com.cineswift.movie.internal.model.MoviePoster;
import com.cineswift.movie.internal.repository.MoviePosterRepository;
import com.cineswift.movie.internal.repository.MovieRepository;
import com.cineswift.movie.internal.validation.ImageValidator;
import com.cineswift.movie.internal.validation.ValidatedImageMetadata;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class MoviePosterServiceImpl implements MoviePosterService {

    private final MovieRepository movieRepository;
    private final MoviePosterRepository moviePosterRepository;
    private final MoviePosterPersistenceService moviePosterPersistenceService;
    private final CloudinaryStorageClient cloudinaryStorageClient;
    private final ImageValidator imageValidator;

    @Override
    public AdminMoviePosterResponse uploadPoster(Long movieId, MultipartFile file) {
        if (!movieRepository.existsById(movieId)) {
            throw new ResourceNotFoundException("Movie not found with id: " + movieId);
        }

        if (!cloudinaryStorageClient.isEnabled()) {
            throw new ServiceUnavailableException("Cloudinary poster storage integration is disabled");
        }

        ValidatedImageMetadata metadata = imageValidator.validate(file);

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new IllegalArgumentException("Failed to read image file data", e);
        }

        String publicId = "movies/" + movieId + "/posters/" + UUID.randomUUID();
        CloudinaryUploadResult uploadResult = cloudinaryStorageClient.uploadImage(bytes, null, publicId);

        try {
            MoviePoster savedPoster = moviePosterPersistenceService.persistPosterRecord(movieId, uploadResult, metadata);
            return toAdminResponse(savedPoster);
        } catch (Exception dbEx) {
            log.error("Database persistence failed for poster {}. Executing compensating deletion...", uploadResult.publicId(), dbEx);
            try {
                cloudinaryStorageClient.deleteImage(uploadResult.publicId());
            } catch (Exception compEx) {
                log.warn("Failed to delete orphaned Cloudinary asset {} during compensation: {}",
                        uploadResult.publicId(), compEx.getMessage());
            }
            throw dbEx;
        }
    }

    @Override
    public AdminMoviePosterResponse replacePoster(Long movieId, Long posterId, MultipartFile file) {
        if (!movieRepository.existsById(movieId)) {
            throw new ResourceNotFoundException("Movie not found with id: " + movieId);
        }

        MoviePoster existingPoster = moviePosterRepository.findById(posterId)
                .orElseThrow(() -> new ResourceNotFoundException("Poster " + posterId + " not found on movie " + movieId));
        if (!existingPoster.getMovie().getMovieId().equals(movieId)) {
            throw new ResourceNotFoundException("Poster " + posterId + " not found on movie " + movieId);
        }

        if (!cloudinaryStorageClient.isEnabled()) {
            throw new ServiceUnavailableException("Cloudinary poster storage integration is disabled");
        }

        ValidatedImageMetadata metadata = imageValidator.validate(file);

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new IllegalArgumentException("Failed to read image file data", e);
        }

        String newPublicId = "movies/" + movieId + "/posters/" + UUID.randomUUID();
        CloudinaryUploadResult uploadResult = cloudinaryStorageClient.uploadImage(bytes, null, newPublicId);

        PosterReplacementResult replacementResult;
        try {
            replacementResult = moviePosterPersistenceService.replacePosterRecord(movieId, posterId, uploadResult, metadata);
        } catch (Exception dbEx) {
            log.error("Database replacement failed for poster {}. Executing compensating deletion...", uploadResult.publicId(), dbEx);
            try {
                cloudinaryStorageClient.deleteImage(uploadResult.publicId());
            } catch (Exception compEx) {
                log.warn("Failed to delete orphaned Cloudinary asset {} during compensation: {}",
                        uploadResult.publicId(), compEx.getMessage());
            }
            throw dbEx;
        }

        // Now that the database transaction has successfully committed, delete old asset if it was Cloudinary-managed
        if (replacementResult.oldPublicId() != null && !replacementResult.oldPublicId().isBlank()) {
            try {
                cloudinaryStorageClient.deleteImage(replacementResult.oldPublicId());
            } catch (Exception e) {
                log.warn("Failed to delete superseded Cloudinary asset {}: {}", replacementResult.oldPublicId(), e.getMessage());
            }
        }

        return toAdminResponse(replacementResult.savedPoster());
    }

    @Override
    public void deletePoster(Long movieId, Long posterId) {
        if (!movieRepository.existsById(movieId)) {
            throw new ResourceNotFoundException("Movie not found with id: " + movieId);
        }

        MoviePoster existingPoster = moviePosterRepository.findById(posterId)
                .orElseThrow(() -> new ResourceNotFoundException("Poster " + posterId + " not found on movie " + movieId));
        if (!existingPoster.getMovie().getMovieId().equals(movieId)) {
            throw new ResourceNotFoundException("Poster " + posterId + " not found on movie " + movieId);
        }

        boolean isCloudinaryManaged = existingPoster.getCloudinaryPublicId() != null
                && !existingPoster.getCloudinaryPublicId().isBlank();

        // Fail-fast guard: If Cloudinary is disabled and poster is Cloudinary-managed, fail BEFORE database deletion!
        if (isCloudinaryManaged && !cloudinaryStorageClient.isEnabled()) {
            throw new ServiceUnavailableException("Cloudinary poster storage integration is disabled");
        }

        String publicIdToDelete = moviePosterPersistenceService.deletePosterRecord(movieId, posterId);

        if (publicIdToDelete != null && !publicIdToDelete.isBlank()) {
            try {
                cloudinaryStorageClient.deleteImage(publicIdToDelete);
            } catch (Exception e) {
                log.warn("Failed to delete Cloudinary asset {} after database deletion: {}", publicIdToDelete, e.getMessage());
            }
        }
    }

    @Override
    public List<AdminMoviePosterResponse> getPosters(Long movieId) {
        if (!movieRepository.existsById(movieId)) {
            throw new ResourceNotFoundException("Movie not found with id: " + movieId);
        }

        List<MoviePoster> posters = moviePosterRepository.findByMovieMovieIdOrderByPosterIdAsc(movieId);
        return posters.stream()
                .map(this::toAdminResponse)
                .toList();
    }

    private AdminMoviePosterResponse toAdminResponse(MoviePoster poster) {
        String storageProvider = (poster.getCloudinaryPublicId() != null && !poster.getCloudinaryPublicId().isBlank())
                ? "CLOUDINARY"
                : "EXTERNAL";

        return AdminMoviePosterResponse.builder()
                .posterId(poster.getPosterId())
                .posterUrl(poster.getPosterUrl())
                .format(poster.getFormat())
                .width(poster.getWidth())
                .height(poster.getHeight())
                .bytes(poster.getBytes())
                .storageProvider(storageProvider)
                .createdAt(poster.getCreatedAt())
                .build();
    }
}
