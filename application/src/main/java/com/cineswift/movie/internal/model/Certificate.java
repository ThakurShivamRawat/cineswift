package com.cineswift.movie.internal.model;

import com.cineswift.movie.api.model.CertificateStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "certificates")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Certificate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "certificate_id")
    private Long certificateId;

    @Column(name = "certificate_symbol", nullable = false, length = 50)
    private String certificateSymbol;

    @Column(name = "certificate_description", length = 255)
    private String certificateDescription;

    @Enumerated(EnumType.STRING)
    @Column(name = "certificate_status", nullable = false, length = 20)
    @Builder.Default
    private CertificateStatus certificateStatus = CertificateStatus.ACTIVE;

    @PrePersist
    public void prePersist() {
        if (this.certificateStatus == null) {
            this.certificateStatus = CertificateStatus.ACTIVE;
        }
    }
}
