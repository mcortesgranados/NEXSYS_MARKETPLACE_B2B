package com.nexsys.marketplace.subscriptions.app;

import jakarta.validation.constraints.Size;

/** Motivo de revocacion del entitlement (WF-35); por defecto {@code ENTITLEMENT_REVOKED}. */
public record RevokeEntitlementRequest(
        @Size(max = 500) String reason
) {
}
