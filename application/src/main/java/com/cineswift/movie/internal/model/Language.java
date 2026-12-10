package com.cineswift.movie.internal.model;

import com.cineswift.movie.api.model.LanguageStatus;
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
@Table(name = "languages")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Language {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "language_id")
    private Long languageId;

    @Column(name = "language_name", nullable = false)
    private String languageName;

    @Enumerated(EnumType.STRING)
    @Column(name = "language_status", nullable = false, length = 20)
    @Builder.Default
    private LanguageStatus languageStatus = LanguageStatus.ACTIVE;

    @PrePersist
    public void prePersist() {
        if (this.languageStatus == null) {
            this.languageStatus = LanguageStatus.ACTIVE;
        }
    }
}
