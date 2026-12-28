package com.nexsys.marketplace.billing.domain;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InvoiceRepository {

    Optional<Invoice> findById(UUID id);

    Optional<Invoice> findActiveBySource(InvoiceSourceType sourceType, UUID sourceId);

    List<Invoice> list(UUID tenantId, InvoiceStatus status);

    List<Invoice> listByStatuses(UUID tenantId, Collection<InvoiceStatus> statuses);

    /** Facturas de una suscripcion, la mas reciente primero (notas credito de E10). */
    List<Invoice> listBySubscription(UUID subscriptionId);

    Invoice save(Invoice invoice);

    Invoice saveAndFlush(Invoice invoice);
}
