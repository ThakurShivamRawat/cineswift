package com.cineswift.movie.api.service;

import com.cineswift.movie.api.dto.CertificateResponse;
import com.cineswift.movie.api.dto.CreateCertificateRequest;
import com.cineswift.movie.api.dto.UpdateCertificateRequest;

import java.util.List;

public interface CertificateService {

    CertificateResponse createCertificate(CreateCertificateRequest request);

    CertificateResponse getCertificateById(Long certificateId);

    CertificateResponse getCertificateById(Long certificateId, boolean isAdmin);

    List<CertificateResponse> getAllCertificates();

    List<CertificateResponse> getAllCertificates(boolean isAdmin);

    CertificateResponse updateCertificate(Long certificateId, UpdateCertificateRequest request);

    void deactivateCertificate(Long certificateId);

    CertificateResponse reactivateCertificate(Long certificateId);

    void deleteCertificate(Long certificateId);
}
