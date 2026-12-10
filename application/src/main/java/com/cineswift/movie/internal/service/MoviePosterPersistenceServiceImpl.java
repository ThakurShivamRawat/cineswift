package com.cineswift.movie.internal.service;

import com.cineswift.common.exception.ResourceNotFoundException;
import com.cineswift.movie.internal.cloudinary.CloudinaryUploadResult;
import com.cineswift.movie.internal.model.Movie;
import com.cineswift.movie.internal.model.MoviePoster;
import com.cineswift.movie.internal.repository.MoviePosterRepository;
import com.cineswift.movie.internal.repository.MovieRepository;
import com.cineswift.movie.internal.validation.ValidatedImageMetadata;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class MoviePosterPersistenceServiceImpl implements MoviePosterPersistenceService {

    private final MovieRepository movieRepository;
    private final MoviePosterRepository moviePosterRepository;

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public MoviePoster persistPosterRecord(Long movieId, CloudinaryUploadResult uploadResult, ValidatedImageMetadata metadata) {
        log.info("Persisting movie poster record for movieId: {}, publicId: {}", movieId, uploadResult.publicId());
        Movie movie = movieRepository.findById(movieId)
                .orElseThrow(() -> new ResourceNotFoundException("Movie not found with id: " + movieId));

        MoviePoster poster = MoviePoster.builder()
                .movie(movie)
                .posterUrl(uploadResult.deliveryUrl())
                .cloudinaryPublicId(uploadResult.publicId())
                .cloudinaryAssetId(uploadResult.assetId())
                .format(metadata.format())
                .width(metadata.width())
                .height(metadata.height())
                .bytes(metadata.bytes())
                .build();

        return moviePosterRepository.save(poster);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public PosterReplacementResult replacePosterRecord(Long movieId, Long posterId, CloudinaryUploadResult uploadResult, ValidatedImageMetadata metadata) {
        log.info("Replacing movie poster record for movieId: {}, posterId: {}, newPublicId: {}",
                movieId, posterId, uploadResult.publicId());

        MoviePoster poster = moviePosterRepository.findByPosterIdAndMovieIdForUpdate(posterId, movieId)
                .orElseThrow(() -> new ResourceNotFoundException("Poster " + posterId + " not found on movie " + movieId));

        String oldPublicId = poster.getCloudinaryPublicId();

        poster.setPosterUrl(uploadResult.deliveryUrl());
        poster.setCloudinaryPublicId(uploadResult.publicId());
        poster.setCloudinaryAssetId(uploadResult.assetId());
        poster.setFormat(metadata.format());
        poster.setWidth(metadata.width());
        poster.setHeight(metadata.height());
        poster.setBytes(metadata.bytes());

        MoviePoster saved = moviePosterRepository.save(poster);
        return new PosterReplacementResult(saved, oldPublicId);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String deletePosterRecord(Long movieId, Long posterId) {
        log.info("Deleting movie poster record for movieId: {}, posterId: {}", movieId, posterId);

        MoviePoster poster = moviePosterRepository.findByPosterIdAndMovieIdForUpdate(posterId, movieId)
                .orElseThrow(() -> new ResourceNotFoundException("Poster " + posterId + " not found on movie " + movieId));

        String publicId = poster.getCloudinaryPublicId();
        moviePosterRepository.delete(poster);
        return publicId;
    }
}
