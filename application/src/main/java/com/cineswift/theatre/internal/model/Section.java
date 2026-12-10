package com.cineswift.theatre.internal.model;

import com.cineswift.theatre.api.model.SectionStatus;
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
        name = "sections",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_sections_auditorium_name",
                        columnNames = {"auditorium_id", "section_name"}
                ),
                @UniqueConstraint(
                        name = "uk_sections_section_auditorium",
                        columnNames = {"section_id", "auditorium_id"}
                )
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Section {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "section_id")
    private Long sectionId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "auditorium_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_sections_auditorium")
    )
    private Auditorium auditorium;

    @Column(name = "section_name", nullable = false)
    private String sectionName;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "section_status", nullable = false)
    private SectionStatus sectionStatus = SectionStatus.ACTIVE;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
        if (this.sectionStatus == null) {
            this.sectionStatus = SectionStatus.ACTIVE;
        }
        if (this.sectionName != null) {
            this.sectionName = this.sectionName.trim().toUpperCase(java.util.Locale.ROOT);
        }
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = Instant.now();
        if (this.sectionName != null) {
            this.sectionName = this.sectionName.trim().toUpperCase(java.util.Locale.ROOT);
        }
    }
}
