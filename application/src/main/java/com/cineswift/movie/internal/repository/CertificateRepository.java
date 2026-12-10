package com.cineswift.movie.internal.repository;

import com.cineswift.movie.api.model.CertificateStatus;
import com.cineswift.movie.internal.model.Certificate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CertificateRepository extends JpaRepository<Certificate, Long> {

    Optional<Certificate> findByCertificateSymbolIgnoreCase(String certificateSymbol);

    boolean existsByCertificateSymbolIgnoreCase(String certificateSymbol);

    boolean existsByCertificateSymbolIgnoreCaseAndCertificateIdNot(String certificateSymbol, Long certificateId);

    @Query("SELECT CASE WHEN COUNT(c) > 0 THEN true ELSE false END FROM Certificate c WHERE LOWER(TRIM(c.certificateSymbol)) = LOWER(TRIM(:symbol))")
    boolean existsByNormalizedSymbol(@Param("symbol") String symbol);

    @Query("SELECT CASE WHEN COUNT(c) > 0 THEN true ELSE false END FROM Certificate c WHERE LOWER(TRIM(c.certificateSymbol)) = LOWER(TRIM(:symbol)) AND c.certificateId != :certificateId")
    boolean existsByNormalizedSymbolAndCertificateIdNot(@Param("symbol") String symbol, @Param("certificateId") Long certificateId);

    @Query("SELECT c FROM Certificate c ORDER BY c.certificateSymbol ASC, c.certificateId ASC")
    List<Certificate> findAllOrdered();

    @Query("SELECT c FROM Certificate c WHERE c.certificateStatus = :status ORDER BY c.certificateSymbol ASC, c.certificateId ASC")
    List<Certificate> findByCertificateStatusOrdered(@Param("status") CertificateStatus status);
}
