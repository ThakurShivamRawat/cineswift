package com.cineswift.booking.api.dto.hold;

import com.cineswift.booking.internal.model.HoldSession;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HoldDetailsResponse {
    private String holdId;
    private Long userId;
    private Long showId;
    private String status;
    private List<Long> seatIds;
    private List<HoldSeatQuoteResponse> quotes;
    private String totalAmount;
    private Long expiresAt;

    public static HoldDetailsResponse from(HoldSession session) {
        if (session == null) {
            return null;
        }
        List<HoldSeatQuoteResponse> quotes = session.getQuotes() == null ? List.of() :
                session.getQuotes().stream()
                        .map(q -> HoldSeatQuoteResponse.builder()
                                .seatId(q.getSeatId())
                                .sectionId(q.getSectionId())
                                .price(q.getPrice())
                                .build())
                        .toList();
        return HoldDetailsResponse.builder()
                .holdId(session.getHoldId())
                .userId(session.getUserId())
                .showId(session.getShowId())
                .status(session.getStatus())
                .seatIds(session.getSeatIds())
                .quotes(quotes)
                .totalAmount(session.getTotalAmount())
                .expiresAt(session.getExpiresAt())
                .build();
    }
}
