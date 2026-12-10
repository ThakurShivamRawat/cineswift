package com.cineswift.movie.internal.mapper;

import com.cineswift.movie.api.dto.CertificateResponse;
import com.cineswift.movie.internal.model.Certificate;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface CertificateMapper {

    CertificateResponse toResponse(Certificate certificate);

    List<CertificateResponse> toResponseList(List<Certificate> certificates);
}
