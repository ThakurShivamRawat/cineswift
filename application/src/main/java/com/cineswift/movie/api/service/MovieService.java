package com.cineswift.movie.api.service;

import com.cineswift.common.dto.PageResponse;
import com.cineswift.movie.api.dto.CreateMovieRequest;
import com.cineswift.movie.api.dto.MovieResponse;
import com.cineswift.movie.api.dto.UpdateMovieRequest;
import com.cineswift.movie.api.model.MovieStatus;

import java.util.List;

public interface MovieService {

    MovieResponse createMovie(CreateMovieRequest request);

    MovieResponse getMovieById(Long movieId);

    MovieResponse getPublicMovie(Long movieId, boolean isAdmin);

    PageResponse<MovieResponse> getMovies(int page, int size, MovieStatus status, boolean isAdmin);

    PageResponse<MovieResponse> getMovies(int page, int size, MovieStatus status, boolean isAdmin, String sortBy, String sortDir);

    PageResponse<MovieResponse> getMovies(int page, int size, MovieStatus status, Long genreId, boolean isAdmin, String sortBy, String sortDir);

    PageResponse<MovieResponse> getMovies(
            int page,
            int size,
            MovieStatus status,
            Long genreId,
            String search,
            Long languageId,
            Long certificateId,
            Long projectionId,
            boolean isAdmin,
            String sortBy,
            String sortDir);

    PageResponse<com.cineswift.movie.api.dto.MovieTheatreShowsResponse> getMovieShowsGroupedByTheatre(
            Long movieId, String city, java.time.LocalDate showDate, int page, int size, boolean isAdmin);

    List<MovieResponse> getAllMovies();

    MovieResponse updateMovie(Long movieId, UpdateMovieRequest request);

    void deleteMovie(Long movieId);

    void deactivateMovie(Long movieId);

    MovieResponse reactivateMovie(Long movieId);

    MovieResponse lockMovieForShare(Long movieId);

    MovieResponse lockMovieForUpdate(Long movieId);
}
