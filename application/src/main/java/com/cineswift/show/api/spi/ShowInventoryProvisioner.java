package com.cineswift.show.api.spi;

public interface ShowInventoryProvisioner {

    void provisionInventoryForShow(Long showId, Long auditoriumId);

    void deprovisionInventoryForShow(Long showId);

    void rebuildInventoryForShow(Long showId, Long newAuditoriumId);
}

