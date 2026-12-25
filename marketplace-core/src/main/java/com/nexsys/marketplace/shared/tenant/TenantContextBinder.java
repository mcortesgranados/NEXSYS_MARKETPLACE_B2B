package com.nexsys.marketplace.shared.tenant;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Vuelve a fijar {@code app.tenant_id} dentro de una transaccion ya abierta. Se usa cuando el tenant se
 * conoce despues de abrir la transaccion (por ejemplo, el alta de un tenant: su propia fila se inserta
 * en el ambito del tenant recien creado).
 */
@Component
public class TenantContextBinder {

    @PersistenceContext
    private EntityManager entityManager;

    private final boolean enabled;

    public TenantContextBinder(@Value("${nexsys.tenancy.bind-tenant:true}") boolean enabled) {
        this.enabled = enabled;
    }

    public void applyCurrent() {
        if (!enabled) {
            return;
        }
        String tenantId = TenantContextHolder.current().map(UUID::toString).orElse("");
        entityManager.createNativeQuery(
                        "select set_config('" + TenantAwareJpaTransactionManager.TENANT_SETTING + "', ?1, true)")
                .setParameter(1, tenantId)
                .getSingleResult();
    }
}
