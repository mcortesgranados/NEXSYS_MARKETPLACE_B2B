package com.nexsys.marketplace.subscriptions.app;

import com.nexsys.marketplace.subscriptions.domain.Subscription;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record SubscriptionResponse(
        UUID id,
        UUID partnerId,
        UUID endCustomerId,
        UUID skuId,
        int quantity,
        int termMonths,
        LocalDate startDate,
        LocalDate endDate,
        boolean autoRenew,
        String status,
        String statusReason,
        String currency,
        BigDecimal unitPrice,
        BigDecimal termAmount,
        String manufacturerSubscriptionId,
        int provisioningAttempts,
        String lastProvisioningError,
        Instant cancelledAt,
        String cancellationReason,
        long version,
        Instant createdAt,
        Instant updatedAt
) {

    public static SubscriptionResponse from(Subscription subscription) {
        return new SubscriptionResponse(
                subscription.getId(), subscription.getPartnerId(), subscription.getEndCustomerId(),
                subscription.getSkuId(), subscription.getQuantity(), subscription.getTermMonths(),
                subscription.getStartDate(), subscription.getEndDate(), subscription.isAutoRenew(),
                subscription.getStatus().name(), subscription.getStatusReason(), subscription.getCurrency(),
                subscription.getUnitPrice(), subscription.termAmount(), subscription.getManufacturerSubscriptionId(),
                subscription.getProvisioningAttempts(), subscription.getLastProvisioningError(),
                subscription.getCancelledAt(), subscription.getCancellationReason(), subscription.getVersion(),
                subscription.getCreatedAt(), subscription.getUpdatedAt());
    }
}
