package com.nexsys.marketplace.billing.infra;

import com.nexsys.marketplace.billing.domain.Invoice;
import com.nexsys.marketplace.billing.domain.InvoiceRepository;
import com.nexsys.marketplace.billing.domain.InvoiceSourceType;
import com.nexsys.marketplace.billing.domain.InvoiceStatus;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaInvoiceRepositoryAdapter implements InvoiceRepository {

    private final InvoiceJpaRepository jpa;

    public JpaInvoiceRepositoryAdapter(InvoiceJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<Invoice> findById(UUID id) {
        return jpa.findByTenantIdAndId(TenantContextHolder.require(), id);
    }

    @Override
    public Optional<Invoice> findActiveBySource(InvoiceSourceType sourceType, UUID sourceId) {
        return jpa.findByTenantIdAndSourceTypeAndSourceIdAndStatusNot(
                TenantContextHolder.require(), sourceType, sourceId, InvoiceStatus.VOID);
    }

    @Override
    public List<Invoice> list(UUID tenantId, InvoiceStatus status) {
        if (status == null) {
            return jpa.findByTenantIdOrderByCreatedAtDesc(tenantId);
        }
        return jpa.findByTenantIdAndStatusOrderByDueAtAsc(tenantId, status);
    }

    @Override
    public List<Invoice> listByStatuses(UUID tenantId, Collection<InvoiceStatus> statuses) {
        return jpa.findByTenantIdAndStatusInOrderByDueAtAsc(tenantId, statuses);
    }

    @Override
    public List<Invoice> listBySubscription(UUID subscriptionId) {
        return jpa.findByTenantIdAndSubscriptionIdOrderByCreatedAtDesc(TenantContextHolder.require(), subscriptionId);
    }

    @Override
    public Invoice save(Invoice invoice) {
        return jpa.save(invoice);
    }

    @Override
    public Invoice saveAndFlush(Invoice invoice) {
        return jpa.saveAndFlush(invoice);
    }
}
