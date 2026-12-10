package com.cineswift.theatre.api.exception;

public class TheatreAccessDeniedException extends RuntimeException {

    public TheatreAccessDeniedException(String message) {
        super(message);
    }
}
