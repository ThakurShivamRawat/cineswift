package com.cineswift.movie.api.exception;

import com.cineswift.common.exception.ResourceNotFoundException;

public class CertificateNotFoundException extends ResourceNotFoundException {
    public CertificateNotFoundException(Long id) {
        super("Certificate not found with id: " + id);
    }
}
