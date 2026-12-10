package com.cineswift.booking.internal.listener;

import com.cineswift.booking.internal.redis.InventoryCacheEvictor;
import com.cineswift.show.api.service.ShowService;
import com.cineswift.theatre.api.event.TheatreHierarchyStatusChangedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class TheatreHierarchyStatusChangedListener {

    private final InventoryCacheEvictor inventoryCacheEvictor;
    private final ShowService showService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onHierarchyStatusChanged(TheatreHierarchyStatusChangedEvent event) {
        log.info("Handling TheatreHierarchyStatusChangedEvent for theatreId: {}, auditoriums: {}",
                event.theatreId(), event.auditoriumIds());
        if (event.auditoriumIds() == null || event.auditoriumIds().isEmpty()) {
            return;
        }

        try {
            List<Long> showIds = showService.findShowIdsByAuditoriumIds(event.auditoriumIds());
            for (Long showId : showIds) {
                inventoryCacheEvictor.evict(showId);
            }
        } catch (Exception e) {
            log.warn("Failed to evict inventory caches after hierarchy status change: {}", e.getMessage());
        }
    }
}

