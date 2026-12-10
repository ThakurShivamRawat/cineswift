package com.cineswift.theatre.api.spi;

import java.util.List;

/**
 * SPI invoked synchronously within the theatre module's transaction (under Auditorium lock)
 * whenever a Section or Seat is deactivated or reactivated, to keep ShowInventory synchronized.
 */
public interface TheatreInventorySyncHandler {

    void onSectionDeactivated(Long auditoriumId, Long sectionId, List<Long> seatIds);

    void onSectionReactivated(Long auditoriumId, Long sectionId, List<Long> seatIds);

    void onSeatDeactivated(Long auditoriumId, Long seatId);

    void onSeatReactivated(Long auditoriumId, Long seatId);
}
