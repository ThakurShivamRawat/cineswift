package com.cineswift.movie.internal.service;

import com.cineswift.movie.internal.model.MoviePoster;

public record PosterReplacementResult(
        MoviePoster savedPoster,
        String oldPublicId
) {}
