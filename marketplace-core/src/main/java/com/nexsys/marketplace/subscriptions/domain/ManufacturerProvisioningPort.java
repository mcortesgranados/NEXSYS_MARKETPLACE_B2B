package com.nexsys.marketplace.subscriptions.domain;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Puerto del fabricante para aprovisionamiento y reconciliacion (WF-37). El adaptador real vive en
 * WF-43 ({@code ManufacturerAdapter}); en este corte hay un stub documentado en
 * {@code subscriptions.infra}.
 */
public interface ManufacturerProvisioningPort {

    /** Pide al fabricante aprovisionar la suscripcion; si no responde lanza {@link ProvisioningUnavailableException}. */
    ProvisioningResult requestProvisioning(ProvisioningRequest request);

    /** Ultima observacion del fabricante sobre el entitlement de una suscripcion (reconciliacion). */
    default Optional<ObservedEntitlement> observe(String manufacturerSubscriptionId) {
        return Optional.empty();
    }

    record ProvisioningRequest(UUID tenantId, UUID subscriptionId, UUID skuId, int quantity, int termMonths) {
    }

    record ProvisioningResult(String manufacturerSubscriptionId, String manufacturerEntitlementId, int seats,
                              Instant expiresAt) {
    }

    /** Foto del fabricante para contrastar asientos suscritos contra asientos observados. */
    record ObservedEntitlement(String manufacturerSubscriptionId, int seats, String source, Instant observedAt) {
    }
}
