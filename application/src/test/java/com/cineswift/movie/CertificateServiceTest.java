package com.cineswift.movie;

import com.cineswift.movie.api.dto.CertificateResponse;
import com.cineswift.movie.api.dto.CreateCertificateRequest;
import com.cineswift.movie.api.dto.UpdateCertificateRequest;
import com.cineswift.movie.api.exception.CertificateDependencyConflictException;
import com.cineswift.movie.api.exception.CertificateNotFoundException;
import com.cineswift.movie.api.exception.DuplicateCertificateException;
import com.cineswift.movie.api.model.CertificateStatus;
import com.cineswift.movie.internal.mapper.CertificateMapper;
import com.cineswift.movie.internal.model.Certificate;
import com.cineswift.movie.internal.repository.CertificateRepository;
import com.cineswift.movie.internal.repository.MovieReleaseRepository;
import com.cineswift.movie.internal.service.CertificateServiceImpl;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CertificateServiceTest {

    @Mock
    private CertificateRepository certificateRepository;

    @Mock
    private MovieReleaseRepository movieReleaseRepository;

    @Mock
    private CertificateMapper certificateMapper;

    @InjectMocks
    private CertificateServiceImpl certificateService;

    @Test
    @DisplayName("createCertificate saves new certificate with trimmed fields and ACTIVE status")
    void createCertificateSuccess() {
        CreateCertificateRequest req = CreateCertificateRequest.builder()
                .certificateSymbol("  UA  ")
                .certificateDescription("  Parental Guidance  ")
                .build();
        Certificate saved = Certificate.builder()
                .certificateId(1L)
                .certificateSymbol("UA")
                .certificateDescription("Parental Guidance")
                .certificateStatus(CertificateStatus.ACTIVE)
                .build();
        CertificateResponse res = CertificateResponse.builder()
                .certificateId(1L)
                .certificateSymbol("UA")
                .certificateDescription("Parental Guidance")
                .certificateStatus(CertificateStatus.ACTIVE)
                .build();

        when(certificateRepository.existsByNormalizedSymbol("UA")).thenReturn(false);
        when(certificateRepository.saveAndFlush(any(Certificate.class))).thenReturn(saved);
        when(certificateMapper.toResponse(saved)).thenReturn(res);

        CertificateResponse actual = certificateService.createCertificate(req);

        assertThat(actual.getCertificateSymbol()).isEqualTo("UA");
        assertThat(actual.getCertificateDescription()).isEqualTo("Parental Guidance");
        assertThat(actual.getCertificateStatus()).isEqualTo(CertificateStatus.ACTIVE);

        ArgumentCaptor<Certificate> captor = ArgumentCaptor.forClass(Certificate.class);
        verify(certificateRepository).saveAndFlush(captor.capture());
        Certificate passed = captor.getValue();
        assertThat(passed.getCertificateSymbol()).isEqualTo("UA");
        assertThat(passed.getCertificateDescription()).isEqualTo("Parental Guidance");
        assertThat(passed.getCertificateStatus()).isEqualTo(CertificateStatus.ACTIVE);
    }

    @Test
    @DisplayName("createCertificate normalizes blank description to null")
    void createCertificateBlankDescriptionNormalizedToNull() {
        CreateCertificateRequest req = CreateCertificateRequest.builder()
                .certificateSymbol("U")
                .certificateDescription("   ")
                .build();
        Certificate saved = Certificate.builder()
                .certificateId(2L)
                .certificateSymbol("U")
                .certificateDescription(null)
                .certificateStatus(CertificateStatus.ACTIVE)
                .build();
        CertificateResponse res = CertificateResponse.builder()
                .certificateId(2L)
                .certificateSymbol("U")
                .certificateDescription(null)
                .certificateStatus(CertificateStatus.ACTIVE)
                .build();

        when(certificateRepository.existsByNormalizedSymbol("U")).thenReturn(false);
        when(certificateRepository.saveAndFlush(any(Certificate.class))).thenReturn(saved);
        when(certificateMapper.toResponse(saved)).thenReturn(res);

        CertificateResponse actual = certificateService.createCertificate(req);
        assertThat(actual.getCertificateDescription()).isNull();

        ArgumentCaptor<Certificate> captor = ArgumentCaptor.forClass(Certificate.class);
        verify(certificateRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getCertificateDescription()).isNull();
    }

    @Test
    @DisplayName("createCertificate throws DuplicateCertificateException on duplicate symbol")
    void createCertificateDuplicateThrows() {
        CreateCertificateRequest req = CreateCertificateRequest.builder().certificateSymbol("UA").build();
        when(certificateRepository.existsByNormalizedSymbol("UA")).thenReturn(true);

        assertThatThrownBy(() -> certificateService.createCertificate(req))
                .isInstanceOf(DuplicateCertificateException.class);
    }

    @Test
    @DisplayName("createCertificate translates DataIntegrityViolationException on duplicate index collision")
    void createCertificateDataIntegrityViolationThrows() {
        CreateCertificateRequest req = CreateCertificateRequest.builder().certificateSymbol("UA").build();
        when(certificateRepository.existsByNormalizedSymbol("UA")).thenReturn(false);
        when(certificateRepository.saveAndFlush(any(Certificate.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key value violates unique constraint \"uk_certificates_normalized_symbol\""));

        assertThatThrownBy(() -> certificateService.createCertificate(req))
                .isInstanceOf(DuplicateCertificateException.class);
    }

    @Test
    @DisplayName("getCertificateById returns certificate for active record")
    void getCertificateByIdActive() {
        Certificate cert = Certificate.builder()
                .certificateId(1L)
                .certificateSymbol("UA")
                .certificateStatus(CertificateStatus.ACTIVE)
                .build();
        CertificateResponse res = CertificateResponse.builder()
                .certificateId(1L)
                .certificateSymbol("UA")
                .certificateStatus(CertificateStatus.ACTIVE)
                .build();

        when(certificateRepository.findById(1L)).thenReturn(Optional.of(cert));
        when(certificateMapper.toResponse(cert)).thenReturn(res);

        CertificateResponse actual = certificateService.getCertificateById(1L, false);
        assertThat(actual.getCertificateSymbol()).isEqualTo("UA");
    }

    @Test
    @DisplayName("getCertificateById throws CertificateNotFoundException when inactive and caller is not admin")
    void getCertificateByIdInactiveNonAdminThrows() {
        Certificate cert = Certificate.builder()
                .certificateId(1L)
                .certificateSymbol("UA")
                .certificateStatus(CertificateStatus.INACTIVE)
                .build();

        when(certificateRepository.findById(1L)).thenReturn(Optional.of(cert));

        assertThatThrownBy(() -> certificateService.getCertificateById(1L, false))
                .isInstanceOf(CertificateNotFoundException.class);
    }

    @Test
    @DisplayName("getCertificateById returns inactive certificate when caller is admin")
    void getCertificateByIdInactiveAdminReturns() {
        Certificate cert = Certificate.builder()
                .certificateId(1L)
                .certificateSymbol("UA")
                .certificateStatus(CertificateStatus.INACTIVE)
                .build();
        CertificateResponse res = CertificateResponse.builder()
                .certificateId(1L)
                .certificateSymbol("UA")
                .certificateStatus(CertificateStatus.INACTIVE)
                .build();

        when(certificateRepository.findById(1L)).thenReturn(Optional.of(cert));
        when(certificateMapper.toResponse(cert)).thenReturn(res);

        CertificateResponse actual = certificateService.getCertificateById(1L, true);
        assertThat(actual.getCertificateStatus()).isEqualTo(CertificateStatus.INACTIVE);
    }

    @Test
    @DisplayName("getAllCertificates returns only active certificates for non-admin")
    void getAllCertificatesNonAdmin() {
        Certificate cert = Certificate.builder()
                .certificateId(1L)
                .certificateSymbol("UA")
                .certificateStatus(CertificateStatus.ACTIVE)
                .build();
        CertificateResponse res = CertificateResponse.builder()
                .certificateId(1L)
                .certificateSymbol("UA")
                .certificateStatus(CertificateStatus.ACTIVE)
                .build();

        when(certificateRepository.findByCertificateStatusOrdered(CertificateStatus.ACTIVE))
                .thenReturn(List.of(cert));
        when(certificateMapper.toResponseList(List.of(cert))).thenReturn(List.of(res));

        List<CertificateResponse> actual = certificateService.getAllCertificates(false);
        assertThat(actual).containsExactly(res);
    }

    @Test
    @DisplayName("getAllCertificates returns all certificates for admin")
    void getAllCertificatesAdmin() {
        Certificate cert = Certificate.builder()
                .certificateId(1L)
                .certificateSymbol("UA")
                .certificateStatus(CertificateStatus.INACTIVE)
                .build();
        CertificateResponse res = CertificateResponse.builder()
                .certificateId(1L)
                .certificateSymbol("UA")
                .certificateStatus(CertificateStatus.INACTIVE)
                .build();

        when(certificateRepository.findAllOrdered()).thenReturn(List.of(cert));
        when(certificateMapper.toResponseList(List.of(cert))).thenReturn(List.of(res));

        List<CertificateResponse> actual = certificateService.getAllCertificates(true);
        assertThat(actual).containsExactly(res);
    }

    @Test
    @DisplayName("updateCertificate updates symbol and description while preserving existing status")
    void updateCertificateSuccess() {
        Certificate existing = Certificate.builder()
                .certificateId(1L)
                .certificateSymbol("Old")
                .certificateDescription("Old Desc")
                .certificateStatus(CertificateStatus.INACTIVE)
                .build();
        UpdateCertificateRequest req = UpdateCertificateRequest.builder()
                .certificateSymbol("  New  ")
                .certificateDescription("  New Desc  ")
                .build();
        Certificate updated = Certificate.builder()
                .certificateId(1L)
                .certificateSymbol("New")
                .certificateDescription("New Desc")
                .certificateStatus(CertificateStatus.INACTIVE)
                .build();
        CertificateResponse res = CertificateResponse.builder()
                .certificateId(1L)
                .certificateSymbol("New")
                .certificateDescription("New Desc")
                .certificateStatus(CertificateStatus.INACTIVE)
                .build();

        when(certificateRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(certificateRepository.existsByNormalizedSymbolAndCertificateIdNot("New", 1L)).thenReturn(false);
        when(certificateRepository.saveAndFlush(existing)).thenReturn(updated);
        when(certificateMapper.toResponse(updated)).thenReturn(res);

        CertificateResponse actual = certificateService.updateCertificate(1L, req);

        assertThat(actual.getCertificateSymbol()).isEqualTo("New");
        assertThat(actual.getCertificateStatus()).isEqualTo(CertificateStatus.INACTIVE);
        assertThat(existing.getCertificateStatus()).isEqualTo(CertificateStatus.INACTIVE);
    }

    @Test
    @DisplayName("updateCertificate omitted or null description sets description to null (full-replacement PUT)")
    void updateCertificateOmittedDescriptionSetsNull() {
        Certificate existing = Certificate.builder()
                .certificateId(1L)
                .certificateSymbol("UA")
                .certificateDescription("Existing Desc")
                .certificateStatus(CertificateStatus.ACTIVE)
                .build();
        UpdateCertificateRequest req = UpdateCertificateRequest.builder()
                .certificateSymbol("UA")
                .certificateDescription(null)
                .build();
        Certificate updated = Certificate.builder()
                .certificateId(1L)
                .certificateSymbol("UA")
                .certificateDescription(null)
                .certificateStatus(CertificateStatus.ACTIVE)
                .build();
        CertificateResponse res = CertificateResponse.builder()
                .certificateId(1L)
                .certificateSymbol("UA")
                .certificateDescription(null)
                .certificateStatus(CertificateStatus.ACTIVE)
                .build();

        when(certificateRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(certificateRepository.existsByNormalizedSymbolAndCertificateIdNot("UA", 1L)).thenReturn(false);
        when(certificateRepository.saveAndFlush(existing)).thenReturn(updated);
        when(certificateMapper.toResponse(updated)).thenReturn(res);

        CertificateResponse actual = certificateService.updateCertificate(1L, req);

        assertThat(actual.getCertificateDescription()).isNull();
        assertThat(existing.getCertificateDescription()).isNull();
    }

    @Test
    @DisplayName("deactivateCertificate sets status to INACTIVE idempotently")
    void deactivateCertificateSuccess() {
        Certificate cert = Certificate.builder()
                .certificateId(1L)
                .certificateStatus(CertificateStatus.ACTIVE)
                .build();

        when(certificateRepository.findById(1L)).thenReturn(Optional.of(cert));

        certificateService.deactivateCertificate(1L);

        assertThat(cert.getCertificateStatus()).isEqualTo(CertificateStatus.INACTIVE);
        verify(certificateRepository).saveAndFlush(cert);
    }

    @Test
    @DisplayName("deactivateCertificate is no-op if already INACTIVE")
    void deactivateCertificateAlreadyInactive() {
        Certificate cert = Certificate.builder()
                .certificateId(1L)
                .certificateStatus(CertificateStatus.INACTIVE)
                .build();

        when(certificateRepository.findById(1L)).thenReturn(Optional.of(cert));

        certificateService.deactivateCertificate(1L);

        verify(certificateRepository, never()).saveAndFlush(cert);
    }

    @Test
    @DisplayName("reactivateCertificate sets status to ACTIVE idempotently")
    void reactivateCertificateSuccess() {
        Certificate cert = Certificate.builder()
                .certificateId(1L)
                .certificateStatus(CertificateStatus.INACTIVE)
                .build();
        Certificate saved = Certificate.builder()
                .certificateId(1L)
                .certificateStatus(CertificateStatus.ACTIVE)
                .build();
        CertificateResponse res = CertificateResponse.builder()
                .certificateId(1L)
                .certificateStatus(CertificateStatus.ACTIVE)
                .build();

        when(certificateRepository.findById(1L)).thenReturn(Optional.of(cert));
        when(certificateRepository.saveAndFlush(cert)).thenReturn(saved);
        when(certificateMapper.toResponse(saved)).thenReturn(res);

        CertificateResponse actual = certificateService.reactivateCertificate(1L);

        assertThat(actual.getCertificateStatus()).isEqualTo(CertificateStatus.ACTIVE);
    }

    @Test
    @DisplayName("deleteCertificate throws CertificateDependencyConflictException when releases reference it")
    void deleteCertificateConflictThrows() {
        Certificate cert = Certificate.builder().certificateId(1L).build();
        when(certificateRepository.findById(1L)).thenReturn(Optional.of(cert));
        when(movieReleaseRepository.existsByCertificateCertificateId(1L)).thenReturn(true);

        assertThatThrownBy(() -> certificateService.deleteCertificate(1L))
                .isInstanceOf(CertificateDependencyConflictException.class);
    }

    @Test
    @DisplayName("deleteCertificate deletes certificate when unreferenced")
    void deleteCertificateSuccess() {
        Certificate cert = Certificate.builder().certificateId(1L).build();
        when(certificateRepository.findById(1L)).thenReturn(Optional.of(cert));
        when(movieReleaseRepository.existsByCertificateCertificateId(1L)).thenReturn(false);

        certificateService.deleteCertificate(1L);

        verify(certificateRepository).delete(cert);
        verify(certificateRepository).flush();
    }
}
