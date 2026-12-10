package com.cineswift.movie.api.exception;

public class YouTubeServiceUnavailableException extends RuntimeException {

    public YouTubeServiceUnavailableException(String message) {
        super(message);
    }

    public YouTubeServiceUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}

