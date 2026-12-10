package com.cineswift.show.internal.guard;

import com.cineswift.common.exception.ConflictException;
import com.cineswift.show.internal.repository.ShowRepository;
import com.cineswift.theatre.api.spi.TheatreLayoutGuard;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class ShowTheatreLayoutGuard implements TheatreLayoutGuard {

    private final ShowRepository showRepository;

    @Override
    public void validateCanModifyLayout(Long auditoriumId) {
        if (auditoriumId == null) {
            return;
        }

        boolean hasShows = showRepository.existsByAuditoriumId(auditoriumId);
        if (hasShows) {
            log.warn("Physical layout modification blocked: shows exist for auditorium {}", auditoriumId);
            throw new ConflictException("Physical layout is frozen: shows exist for auditorium " + auditoriumId);
        }
    }
}

