package com.cineswift.booking.api.dto.inventory;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ShowInventoryResponse {
    private Long showId;
    private Long auditoriumId;
    private List<SectionInventoryResponse> sections;
}

