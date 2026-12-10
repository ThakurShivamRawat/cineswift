package com.cineswift.theatre.internal.model;

import com.cineswift.theatre.api.model.AuditoriumStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(
        name = "auditoriums",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_auditoriums_theatre_name",
                        columnNames = {"theatre_id", "auditorium_name"}
                )
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Auditorium {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "auditorium_id")
    private Long auditoriumId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "theatre_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_auditoriums_theatre")
    )
    private Theatre theatre;

    @Column(name = "auditorium_name", nullable = false)
    private String auditoriumName;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "auditorium_status", nullable = false)
    private AuditoriumStatus auditoriumStatus = AuditoriumStatus.ACTIVE;

    @Column(name = "\"rows\"", nullable = false)
    private Integer rows;

    @Column(name = "\"columns\"", nullable = false)
    private Integer columns;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
        if (this.auditoriumStatus == null) {
            this.auditoriumStatus = AuditoriumStatus.ACTIVE;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = Instant.now();
    }
}
