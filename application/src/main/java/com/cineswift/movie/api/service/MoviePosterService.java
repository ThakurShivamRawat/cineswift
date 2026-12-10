package com.cineswift.movie.api.service;

import com.cineswift.movie.api.dto.AdminMoviePosterResponse;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

public interface MoviePosterService {
    AdminMoviePosterResponse uploadPoster(Long movieId, MultipartFile file);
    AdminMoviePosterResponse replacePoster(Long movieId, Long posterId, MultipartFile file);
    void deletePoster(Long movieId, Long posterId);
    List<AdminMoviePosterResponse> getPosters(Long movieId);
}
