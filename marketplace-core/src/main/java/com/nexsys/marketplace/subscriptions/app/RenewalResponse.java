package com.nexsys.marketplace.subscriptions.app;

import com.nexsys.marketplace.subscriptions.domain.Renewal;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record RenewalResponse(
        UUID id,
        UUID subscriptionId,
        LocalDate dueDate,
        String status,
        String currency,
        BigDecimal amount,
        UUID priceCalculationId,
        Instant createdAt,
        Instant updatedAt,
        Instant completedAt
) {

    public static RenewalResponse from(Renewal renewal) {
        return new RenewalResponse(renewal.getId(), renewal.getSubscriptionId(), renewal.getDueDate(),
                renewal.getStatus().name(), renewal.getCurrency(), renewal.getAmount(), renewal.getPriceCalculationId(),
                renewal.getCreatedAt(), renewal.getUpdatedAt(), renewal.getCompletedAt());
    }
}
