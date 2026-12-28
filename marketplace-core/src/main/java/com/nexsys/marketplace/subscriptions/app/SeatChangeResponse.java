package com.nexsys.marketplace.subscriptions.app;

import com.nexsys.marketplace.subscriptions.domain.SeatChange;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record SeatChangeResponse(
        UUID id,
        UUID subscriptionId,
        UUID seatChangeId,
        LocalDate effectiveDate,
        int delta,
        int quantityBefore,
        int quantityAfter,
        BigDecimal prorationAmount,
        String currency,
        String status,
        Instant createdAt
) {

    public static SeatChangeResponse from(SeatChange change) {
        return new SeatChangeResponse(change.getId(), change.getSubscriptionId(), change.getSeatChangeId(),
                change.getEffectiveDate(), change.getDelta(), change.getQuantityBefore(), change.getQuantityAfter(),
                change.getProrationAmount(), change.getCurrency(), change.getStatus().name(), change.getCreatedAt());
    }
}
