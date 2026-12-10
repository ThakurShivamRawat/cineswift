package com.cineswift.movie.api.service;

import com.cineswift.movie.api.dto.CreateGenreRequest;
import com.cineswift.movie.api.dto.GenreResponse;
import com.cineswift.movie.api.dto.UpdateGenreRequest;

import java.util.List;

public interface GenreService {

    GenreResponse createGenre(CreateGenreRequest request);

    GenreResponse getGenreById(Long genreId);

    GenreResponse getGenreById(Long genreId, boolean isAdmin);

    List<GenreResponse> getAllGenres();

    List<GenreResponse> getAllGenres(boolean isAdmin);

    GenreResponse updateGenre(Long genreId, UpdateGenreRequest request);

    void deactivateGenre(Long genreId);

    GenreResponse reactivateGenre(Long genreId);

    void deleteGenre(Long genreId);
}
