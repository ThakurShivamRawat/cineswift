package com.cineswift.movie.internal.service;

import com.cineswift.movie.internal.cloudinary.CloudinaryUploadResult;
import com.cineswift.movie.internal.model.MoviePoster;
import com.cineswift.movie.internal.validation.ValidatedImageMetadata;

public interface MoviePosterPersistenceService {

    MoviePoster persistPosterRecord(Long movieId, CloudinaryUploadResult uploadResult, ValidatedImageMetadata metadata);

    PosterReplacementResult replacePosterRecord(Long movieId, Long posterId, CloudinaryUploadResult uploadResult, ValidatedImageMetadata metadata);

    String deletePosterRecord(Long movieId, Long posterId);
}
