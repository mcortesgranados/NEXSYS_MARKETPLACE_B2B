package com.nexsys.marketplace.tenancy.app;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.outbox.app.OutboxWriter;
import com.nexsys.marketplace.shared.tenant.TenantContextBinder;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import com.nexsys.marketplace.tenancy.domain.Tenant;
import com.nexsys.marketplace.tenancy.domain.TenantRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;

/**
 * Casos de uso del ciclo de vida del tenant: creacion, consulta, suspension y reactivacion.
 *
 * <p>El alta ocurre en el ambito del propio tenant recien creado: con RLS activa, la fila de
 * {@code tenant} solo es insertable si {@code app.tenant_id} coincide con su {@code id}. Los eventos
 * {@code TenantProvisioned} y {@code TenantSuspended} se escriben con {@link OutboxWriter} en la misma
 * transaccion; el relay los publica despues (WF-30).</p>
 */
@Service
public class TenantService {

    static final int EVENT_VERSION = 1;

    private final TenantRepository tenantRepository;
    private final OutboxWriter outboxWriter;
    private final TenantContextBinder tenantContextBinder;

    public TenantService(TenantRepository tenantRepository, OutboxWriter outboxWriter,
                         TenantContextBinder tenantContextBinder) {
        this.tenantRepository = tenantRepository;
        this.outboxWriter = outboxWriter;
        this.tenantContextBinder = tenantContextBinder;
    }

    @Transactional
    public TenantResponse create(CreateTenantRequest request) {
        String normalizedCode = request.code().trim().toUpperCase();
        if (tenantRepository.existsByCode(normalizedCode)) {
            throw new DomainException(ErrorCode.CONFLICT, "Ya existe un tenant con ese codigo");
        }

        Tenant tenant = Tenant.create(
                request.code(),
                request.name(),
                request.type(),
                request.currency(),
                request.timezone()
        );

        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenant.getId())) {
            tenantContextBinder.applyCurrent();
            Tenant saved = tenantRepository.save(tenant);
            outboxWriter.append(saved.getId(), "Tenant", saved.getId(), "TenantProvisioned", EVENT_VERSION, Map.of(
                    "tenantId", saved.getId().toString(),
                    "code", saved.getCode(),
                    "type", saved.getType().name(),
                    "currency", saved.getCurrency()));
            return TenantResponse.from(saved);
        }
    }

    @Transactional(readOnly = true)
    public TenantResponse get(UUID id) {
        return TenantResponse.from(load(id));
    }

    @Transactional
    public TenantResponse suspend(UUID id, String reason) {
        Tenant tenant = load(id);
        tenant.suspend();
        Tenant saved = tenantRepository.save(tenant);
        outboxWriter.append(saved.getId(), "Tenant", saved.getId(), "TenantSuspended", EVENT_VERSION, Map.of(
                "tenantId", saved.getId().toString(),
                "reason", reason == null ? "" : reason));
        return TenantResponse.from(saved);
    }

    @Transactional
    public TenantResponse reactivate(UUID id) {
        Tenant tenant = load(id);
        tenant.activate();
        return TenantResponse.from(tenantRepository.save(tenant));
    }

    private Tenant load(UUID id) {
        return tenantRepository.findById(id)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Tenant no encontrado: " + id));
    }
}
