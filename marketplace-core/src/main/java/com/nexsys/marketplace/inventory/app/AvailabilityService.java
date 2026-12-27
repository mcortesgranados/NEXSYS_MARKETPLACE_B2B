package com.nexsys.marketplace.inventory.app;

import com.nexsys.marketplace.inventory.domain.AvailabilityPromise;
import com.nexsys.marketplace.inventory.domain.AvailabilityPromiseRepository;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Disponibilidad (WF-21): agrega las promesas observadas del SKU. Siempre devuelve {@code observedAt} y
 * {@code source} (la observacion mas reciente); si no hay ninguna promesa observada responde
 * {@code 404 NOT_FOUND} en lugar de inventar ATP a partir del stock.
 */
@Service
public class AvailabilityService {

    private final AvailabilityPromiseRepository promises;

    public AvailabilityService(AvailabilityPromiseRepository promises) {
        this.promises = promises;
    }

    @Transactional(readOnly = true)
    public AvailabilityResponse get(UUID skuId, UUID partnerId) {
        return find(skuId).orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND,
                "Sin disponibilidad observada para el SKU"));
    }

    /** Variante sin excepcion para otros contextos: vacio si no hay observacion (no marca rollback). */
    @Transactional(readOnly = true)
    public Optional<AvailabilityResponse> find(UUID skuId) {
        UUID tenantId = TenantContextHolder.require();
        List<AvailabilityPromise> observed = promises.findByTenantIdAndSkuId(tenantId, skuId);
        if (observed.isEmpty()) {
            return Optional.empty();
        }
        AvailabilityPromise latest = observed.stream()
                .max(Comparator.comparing(AvailabilityPromise::getObservedAt))
                .orElseThrow();
        int atp = observed.stream().mapToInt(AvailabilityPromise::getAtp).sum();
        int leadTime = observed.stream().mapToInt(AvailabilityPromise::getLeadTimeDays).min().orElse(0);
        boolean backorder = observed.stream().anyMatch(AvailabilityPromise::isBackorderAllowed);
        Instant observedAt = latest.getObservedAt();
        return Optional.of(new AvailabilityResponse(skuId, atp, leadTime, observedAt.toString(), latest.getSource(), backorder));
    }
}
