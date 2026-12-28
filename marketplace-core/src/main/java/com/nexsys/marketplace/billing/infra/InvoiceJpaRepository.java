package com.nexsys.marketplace.billing.infra;

import com.nexsys.marketplace.billing.domain.Invoice;
import com.nexsys.marketplace.billing.domain.InvoiceSourceType;
import com.nexsys.marketplace.billing.domain.InvoiceStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InvoiceJpaRepository extends JpaRepository<Invoice, UUID> {

    Optional<Invoice> findByTenantIdAndId(UUID tenantId, UUID id);

    Optional<Invoice> findByTenantIdAndSourceTypeAndSourceIdAndStatusNot(
            UUID tenantId, InvoiceSourceType sourceType, UUID sourceId, InvoiceStatus status);

    List<Invoice> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);

    List<Invoice> findByTenantIdAndSubscriptionIdOrderByCreatedAtDesc(UUID tenantId, UUID subscriptionId);

    List<Invoice> findByTenantIdAndStatusOrderByDueAtAsc(UUID tenantId, InvoiceStatus status);

    List<Invoice> findByTenantIdAndStatusInOrderByDueAtAsc(UUID tenantId, Collection<InvoiceStatus> statuses);
}
