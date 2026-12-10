package com.cineswift.theatre.internal.model;

import com.cineswift.theatre.api.model.TheatreStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "theatres")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Theatre {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "theatre_id")
    private Long theatreId;

    @Column(name = "owner_user_id", nullable = false)
    private Long ownerUserId;

    @Column(name = "theatre_name", nullable = false)
    private String theatreName;

    @Column(name = "theatre_latitude", nullable = false)
    private Double theatreLatitude;

    @Column(name = "theatre_longitude", nullable = false)
    private Double theatreLongitude;

    @Enumerated(EnumType.STRING)
    @Column(name = "theatre_status", nullable = false)
    @Builder.Default
    private TheatreStatus theatreStatus = TheatreStatus.ACTIVE;

    @Column(name = "state", nullable = false)
    private String state;

    @Column(name = "address_line", nullable = false)
    private String addressLine;

    @Column(name = "locality", nullable = false)
    private String locality;

    @Column(name = "pincode", nullable = false)
    private String pincode;

    @Column(name = "city", nullable = false)
    private String city;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    public void prePersist() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
        if (this.theatreStatus == null) {
            this.theatreStatus = TheatreStatus.ACTIVE;
        }
    }

    @PreUpdate
    public void preUpdate() {
        this.updatedAt = Instant.now();
    }
}
