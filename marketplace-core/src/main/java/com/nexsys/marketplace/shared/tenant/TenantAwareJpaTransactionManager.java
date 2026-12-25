package com.nexsys.marketplace.shared.tenant;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.UUID;

/**
 * Gestor de transacciones que fija el tenant de la transaccion al abrirla: ejecuta
 * {@code select set_config('app.tenant_id', ?, true)} sobre la misma conexion, de modo que la variable
 * solo vive lo que dura la transaccion (equivalente a {@code SET LOCAL}). Sin tenant en contexto fija
 * cadena vacia: RLS no devuelve ni acepta filas.
 */
public class TenantAwareJpaTransactionManager extends JpaTransactionManager {

    public static final String TENANT_SETTING = "app.tenant_id";

    private final boolean bindTenant;

    public TenantAwareJpaTransactionManager(EntityManagerFactory entityManagerFactory, boolean bindTenant) {
        super(entityManagerFactory);
        this.bindTenant = bindTenant;
    }

    @Override
    protected void doBegin(Object transaction, TransactionDefinition definition) {
        super.doBegin(transaction, definition);
        if (!bindTenant) {
            return;
        }
        EntityManagerHolder holder = (EntityManagerHolder) TransactionSynchronizationManager
                .getResource(obtainEntityManagerFactory());
        if (holder != null) {
            applyTenant(holder.getEntityManager());
        }
    }

    private void applyTenant(EntityManager entityManager) {
        String tenantId = TenantContextHolder.current().map(UUID::toString).orElse("");
        entityManager.createNativeQuery("select set_config('" + TENANT_SETTING + "', ?1, true)")
                .setParameter(1, tenantId)
                .getSingleResult();
    }
}
