package com.cineswift.booking.api;

import com.cineswift.booking.api.dto.inventory.ShowInventoryResponse;
import com.cineswift.booking.api.service.ShowInventoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class ShowInventoryController {

    private final ShowInventoryService showInventoryService;

    @GetMapping("/api/shows/{showId}/inventory")
    public ResponseEntity<ShowInventoryResponse> getShowInventory(@PathVariable Long showId) {
        ShowInventoryResponse inventory = showInventoryService.getShowInventory(showId);
        return ResponseEntity.ok(inventory);
    }
}

