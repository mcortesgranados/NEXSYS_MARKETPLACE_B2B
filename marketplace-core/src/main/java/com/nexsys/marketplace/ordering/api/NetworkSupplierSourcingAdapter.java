package com.nexsys.marketplace.ordering.api;

import com.nexsys.marketplace.network.api.SupplierSourcingFacade;
import com.nexsys.marketplace.ordering.domain.SupplierSourcingPort;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/**
 * Adaptador de {@link SupplierSourcingPort} (WF-28): delega en la fachada publica de {@code network.api}.
 * Mantiene a {@code ordering.app} sin dependencias de {@code network.api}.
 */
@Component
public class NetworkSupplierSourcingAdapter implements SupplierSourcingPort {

    private final SupplierSourcingFacade sourcing;

    public NetworkSupplierSourcingAdapter(SupplierSourcingFacade sourcing) {
        this.sourcing = sourcing;
    }

    @Override
    public Optional<Source> sourceForSku(UUID tenantId, UUID skuId) {
        return sourcing.sourceForSku(tenantId, skuId)
                .map(source -> new Source(source.supplierId(), source.active(), source.unitCost(), source.currency()));
    }

    @Override
    public Optional<String> supplierStatus(UUID tenantId, UUID supplierId) {
        return sourcing.supplierStatus(tenantId, supplierId);
    }
}
