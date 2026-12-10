package com.cineswift.theatre.api.event;

import java.util.List;

public record TheatreHierarchyStatusChangedEvent(Long theatreId, List<Long> auditoriumIds) {
}

