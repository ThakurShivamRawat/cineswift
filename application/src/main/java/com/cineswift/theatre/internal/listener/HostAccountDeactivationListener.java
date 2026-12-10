package com.cineswift.theatre.internal.listener;

import com.cineswift.theatre.api.service.TheatreService;
import com.cineswift.user.api.event.HostAccountDeactivatedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class HostAccountDeactivationListener {

    private final TheatreService theatreService;

    @EventListener
    public void onHostAccountDeactivated(HostAccountDeactivatedEvent event) {
        log.info("Handling HostAccountDeactivatedEvent for hostId: {}", event.hostUserId());
        theatreService.deactivateAllTheatresForHost(event.hostUserId());
    }
}

