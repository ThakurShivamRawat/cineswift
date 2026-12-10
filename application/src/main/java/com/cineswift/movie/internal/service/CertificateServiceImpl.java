package com.cineswift.movie.internal.service;

import com.cineswift.common.util.DatabaseConstraintUtils;
import com.cineswift.movie.api.dto.CertificateResponse;
import com.cineswift.movie.api.dto.CreateCertificateRequest;
import com.cineswift.movie.api.dto.UpdateCertificateRequest;
import com.cineswift.movie.api.exception.CertificateDependencyConflictException;
import com.cineswift.movie.api.exception.CertificateNotFoundException;
import com.cineswift.movie.api.exception.DuplicateCertificateException;
import com.cineswift.movie.api.model.CertificateStatus;
import com.cineswift.movie.api.service.CertificateService;
import com.cineswift.movie.internal.mapper.CertificateMapper;
import com.cineswift.movie.internal.model.Certificate;
import com.cineswift.movie.internal.repository.CertificateRepository;
import com.cineswift.movie.internal.repository.MovieReleaseRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class CertificateServiceImpl implements CertificateService {

    private final CertificateRepository certificateRepository;
    private final MovieReleaseRepository movieReleaseRepository;
    private final CertificateMapper certificateMapper;

    @Override
    @Transactional
    public CertificateResponse createCertificate(CreateCertificateRequest request) {
        String symbol = request.getCertificateSymbol().trim();
        if (certificateRepository.existsByNormalizedSymbol(symbol)) {
            throw new DuplicateCertificateException(symbol);
        }

        String description = normalizeDescription(request.getCertificateDescription());

        Certificate certificate = Certificate.builder()
                .certificateSymbol(symbol)
                .certificateDescription(description)
                .certificateStatus(CertificateStatus.ACTIVE)
                .build();

        try {
            Certificate saved = certificateRepository.saveAndFlush(certificate);
            log.info("Created certificate id: {}, symbol: {}", saved.getCertificateId(), saved.getCertificateSymbol());
            return certificateMapper.toResponse(saved);
        } catch (DataIntegrityViolationException ex) {
            if (DatabaseConstraintUtils.isConstraintViolation(ex, "uk_certificates_normalized_symbol", "certificate_symbol", "ukp0ca4acse5pq7hyyff5s34p1b")) {
                throw new DuplicateCertificateException(symbol);
            }
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public CertificateResponse getCertificateById(Long certificateId) {
        return getCertificateById(certificateId, false);
    }

    @Override
    @Transactional(readOnly = true)
    public CertificateResponse getCertificateById(Long certificateId, boolean isAdmin) {
        Certificate certificate = certificateRepository.findById(certificateId)
                .orElseThrow(() -> new CertificateNotFoundException(certificateId));
        if (!isAdmin && certificate.getCertificateStatus() == CertificateStatus.INACTIVE) {
            throw new CertificateNotFoundException(certificateId);
        }
        return certificateMapper.toResponse(certificate);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CertificateResponse> getAllCertificates() {
        return getAllCertificates(false);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CertificateResponse> getAllCertificates(boolean isAdmin) {
        List<Certificate> certificates = isAdmin
                ? certificateRepository.findAllOrdered()
                : certificateRepository.findByCertificateStatusOrdered(CertificateStatus.ACTIVE);
        return certificateMapper.toResponseList(certificates);
    }

    @Override
    @Transactional
    public CertificateResponse updateCertificate(Long certificateId, UpdateCertificateRequest request) {
        Certificate certificate = certificateRepository.findById(certificateId)
                .orElseThrow(() -> new CertificateNotFoundException(certificateId));

        String symbol = request.getCertificateSymbol().trim();
        if (certificateRepository.existsByNormalizedSymbolAndCertificateIdNot(symbol, certificateId)) {
            throw new DuplicateCertificateException(symbol);
        }

        String description = normalizeDescription(request.getCertificateDescription());

        certificate.setCertificateSymbol(symbol);
        certificate.setCertificateDescription(description);

        try {
            Certificate updated = certificateRepository.saveAndFlush(certificate);
            log.info("Updated certificate id: {}, symbol: {}", updated.getCertificateId(), updated.getCertificateSymbol());
            return certificateMapper.toResponse(updated);
        } catch (DataIntegrityViolationException ex) {
            if (DatabaseConstraintUtils.isConstraintViolation(ex, "uk_certificates_normalized_symbol", "certificate_symbol", "ukp0ca4acse5pq7hyyff5s34p1b")) {
                throw new DuplicateCertificateException(symbol);
            }
            throw ex;
        }
    }

    @Override
    @Transactional
    public void deactivateCertificate(Long certificateId) {
        Certificate certificate = certificateRepository.findById(certificateId)
                .orElseThrow(() -> new CertificateNotFoundException(certificateId));

        if (certificate.getCertificateStatus() != CertificateStatus.INACTIVE) {
            certificate.setCertificateStatus(CertificateStatus.INACTIVE);
            certificateRepository.saveAndFlush(certificate);
            log.info("Deactivated certificate id: {}", certificateId);
        } else {
            log.info("Certificate id: {} is already INACTIVE, no-op", certificateId);
        }
    }

    @Override
    @Transactional
    public CertificateResponse reactivateCertificate(Long certificateId) {
        Certificate certificate = certificateRepository.findById(certificateId)
                .orElseThrow(() -> new CertificateNotFoundException(certificateId));

        if (certificate.getCertificateStatus() != CertificateStatus.ACTIVE) {
            certificate.setCertificateStatus(CertificateStatus.ACTIVE);
            certificate = certificateRepository.saveAndFlush(certificate);
            log.info("Reactivated certificate id: {}", certificateId);
        } else {
            log.info("Certificate id: {} is already ACTIVE, returning current entity", certificateId);
        }
        return certificateMapper.toResponse(certificate);
    }

    @Override
    @Transactional
    public void deleteCertificate(Long certificateId) {
        Certificate certificate = certificateRepository.findById(certificateId)
                .orElseThrow(() -> new CertificateNotFoundException(certificateId));

        if (movieReleaseRepository.existsByCertificateCertificateId(certificateId)) {
            throw new CertificateDependencyConflictException(certificateId);
        }

        try {
            certificateRepository.delete(certificate);
            certificateRepository.flush();
            log.info("Deleted certificate id: {}", certificateId);
        } catch (DataIntegrityViolationException ex) {
            if (DatabaseConstraintUtils.isConstraintViolation(ex, "fk_movie_releases_certificate", "movie_releases")) {
                throw new CertificateDependencyConflictException(certificateId);
            }
            throw ex;
        }
    }

    private String normalizeDescription(String description) {
        if (description == null) {
            return null;
        }
        String trimmed = description.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
