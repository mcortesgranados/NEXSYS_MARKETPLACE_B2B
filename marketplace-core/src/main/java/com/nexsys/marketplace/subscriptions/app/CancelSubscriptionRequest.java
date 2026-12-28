package com.nexsys.marketplace.subscriptions.app;

import jakarta.validation.constraints.Size;

/** Motivo de cancelacion (WF-35); queda en la suscripcion y viaja en {@code SubscriptionCancelled}. */
public record CancelSubscriptionRequest(
        @Size(max = 500) String reason
) {

    public static final CancelSubscriptionRequest EMPTY = new CancelSubscriptionRequest(null);
}
