package com.cineswift.movie.api.exception;

import com.cineswift.common.exception.ConflictException;

public class DuplicateCertificateException extends ConflictException {
    public DuplicateCertificateException(String certificateSymbol) {
        super("Certificate already exists with symbol: " + certificateSymbol);
    }
}
