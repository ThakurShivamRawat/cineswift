package com.cineswift.movie.api.service;

import com.cineswift.movie.api.dto.CreateMovieReleaseRequest;
import com.cineswift.movie.api.dto.MovieReleaseResponse;
import com.cineswift.movie.api.dto.UpdateMovieReleaseRequest;

import java.util.List;

public interface MovieReleaseService {

    MovieReleaseResponse createMovieRelease(Long movieId, CreateMovieReleaseRequest request);

    MovieReleaseResponse createMovieRelease(Long movieId, CreateMovieReleaseRequest request, boolean isAdmin);

    MovieReleaseResponse getMovieRelease(Long movieId, Long movieReleaseId);

    MovieReleaseResponse getMovieRelease(Long movieId, Long movieReleaseId, boolean isAdmin);

    List<MovieReleaseResponse> getReleasesForMovie(Long movieId);

    List<MovieReleaseResponse> getReleasesForMovie(Long movieId, boolean isAdmin);

    MovieReleaseResponse updateMovieRelease(Long movieId, Long movieReleaseId, UpdateMovieReleaseRequest request);

    MovieReleaseResponse updateMovieRelease(Long movieId, Long movieReleaseId, UpdateMovieReleaseRequest request, boolean isAdmin);

    void deleteMovieRelease(Long movieId, Long movieReleaseId);

    void deactivateMovieRelease(Long movieId, Long movieReleaseId);

    MovieReleaseResponse reactivateMovieRelease(Long movieId, Long movieReleaseId);

    MovieReleaseResponse reactivateMovieRelease(Long movieId, Long movieReleaseId, boolean isAdmin);

    MovieReleaseResponse lockMovieReleaseForShare(Long movieId, Long movieReleaseId);

    MovieReleaseResponse lockMovieReleaseForUpdate(Long movieId, Long movieReleaseId);
}
