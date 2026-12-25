package com.nexsys.marketplace.ordering.app;

import jakarta.validation.constraints.Size;

/** Motivo de cancelacion; queda en {@code order_status_history}. */
public record CancelOrderRequest(
        @Size(max = 500) String reason
) {

    public static final CancelOrderRequest EMPTY = new CancelOrderRequest(null);
}
