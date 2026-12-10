package com.cineswift.theatre.internal.model;

import com.cineswift.theatre.api.model.SeatStatus;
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
@Table(name = "seats")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Seat {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "seat_id")
    private Long seatId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "section_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_seats_section")
    )
    private Section section;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(
            name = "auditorium_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_seats_auditorium")
    )
    private Auditorium auditorium;

    @Column(name = "row_name", nullable = false)
    private String rowName;

    @Column(name = "seat_position", nullable = false)
    private Integer seatPosition;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "seat_status", nullable = false)
    private SeatStatus seatStatus = SeatStatus.ACTIVE;

    @Column(name = "grid_row", nullable = false)
    private Integer gridRow;

    @Column(name = "grid_col", nullable = false)
    private Integer gridCol;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
        if (this.seatStatus == null) {
            this.seatStatus = SeatStatus.ACTIVE;
        }
        if (this.auditorium == null && this.section != null) {
            this.auditorium = this.section.getAuditorium();
        }
        if (this.rowName != null) {
            this.rowName = this.rowName.trim();
        }
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = Instant.now();
        if (this.auditorium == null && this.section != null) {
            this.auditorium = this.section.getAuditorium();
        }
        if (this.rowName != null) {
            this.rowName = this.rowName.trim();
        }
    }
}
