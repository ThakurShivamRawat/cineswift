package com.cineswift.booking.api.service;

import com.cineswift.booking.api.dto.inventory.ShowInventoryResponse;

public interface ShowInventoryService {

    ShowInventoryResponse getShowInventory(Long showId);
}

