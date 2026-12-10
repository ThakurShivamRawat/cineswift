package com.cineswift.movie.api.dto;

import com.cineswift.movie.api.model.CertificateStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode
public class CertificateResponse {

    private Long certificateId;
    private String certificateSymbol;
    private String certificateDescription;
    private CertificateStatus certificateStatus;
}
