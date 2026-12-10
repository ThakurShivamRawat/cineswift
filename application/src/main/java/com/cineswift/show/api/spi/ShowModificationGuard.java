package com.cineswift.show.api.spi;

public interface ShowModificationGuard {

    void checkShowModifiable(Long showId, ShowConfigurationChange change);

    default void handleShowCancelled(Long showId) {}

    void onShowCancelled(Long showId);
}

