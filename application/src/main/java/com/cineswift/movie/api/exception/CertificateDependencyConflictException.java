package com.cineswift.movie.api.exception;

import com.cineswift.common.exception.ConflictException;

public class CertificateDependencyConflictException extends ConflictException {
    public CertificateDependencyConflictException(Long certificateId) {
        super("Cannot delete certificate with id " + certificateId + " because movie releases are currently associated with it");
    }
}
