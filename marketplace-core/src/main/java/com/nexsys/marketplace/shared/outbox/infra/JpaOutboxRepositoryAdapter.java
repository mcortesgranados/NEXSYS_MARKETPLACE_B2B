package com.nexsys.marketplace.shared.outbox.infra;

import com.nexsys.marketplace.shared.outbox.domain.OutboxEvent;
import com.nexsys.marketplace.shared.outbox.domain.OutboxRepository;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Adaptador JPA del outbox (WF-03/WF-30).
 *
 * <p>{@link #save} hace {@code saveAndFlush} para que el siguiente {@code append} de la misma
 * transaccion vea la fila ya insertada al calcular la version del agregado (un caso de uso puede
 * emitir varios eventos del mismo agregado, por ejemplo {@code OrderPlaced} y {@code OrderConfirmed}).
 * {@link #nextAggregateVersion} cuenta en {@code outbox_event} y, en PostgreSQL, toma un lock
 * transaccional por agregado ({@code pg_advisory_xact_lock}) para que dos transacciones concurrentes
 * no reciban la misma version. En H2 (solo contrato HTTP, nunca concurrencia ni outbox real) se omite
 * el lock.</p>
 */
@Repository
public class JpaOutboxRepositoryAdapter implements OutboxRepository {

    private final OutboxEventJpaRepository jpa;
    private final JdbcTemplate jdbc;
    private volatile Boolean advisoryLocks;

    public JpaOutboxRepositoryAdapter(OutboxEventJpaRepository jpa, JdbcTemplate jdbc) {
        this.jpa = jpa;
        this.jdbc = jdbc;
    }

    @Override
    public OutboxEvent save(OutboxEvent event) {
        return jpa.saveAndFlush(event);
    }

    @Override
    public Optional<OutboxEvent> findById(UUID id) {
        // WF-13: el replay solo resuelve eventos del tenant del contexto (defensa en profundidad ademas de RLS).
        return jpa.findByTenantIdAndId(TenantContextHolder.require(), id);
    }

    @Override
    public int nextAggregateVersion(UUID tenantId, UUID aggregateId) {
        if (supportsAdvisoryLocks()) {
            jdbc.queryForList("SELECT pg_advisory_xact_lock(hashtext('outbox:' || ?::text), hashtext(?::text))",
                    tenantId == null ? "platform" : tenantId.toString(),
                    aggregateId.toString());
        }
        Integer next = jdbc.queryForObject("""
                SELECT COALESCE(MAX(aggregate_version), 0) + 1
                FROM outbox_event
                WHERE tenant_id = ? AND aggregate_id = ?
                """, Integer.class, tenantId, aggregateId);
        return next == null ? 1 : next;
    }

    private boolean supportsAdvisoryLocks() {
        Boolean cached = advisoryLocks;
        if (cached == null) {
            String product = jdbc.execute(
                    (ConnectionCallback<String>) connection -> connection.getMetaData().getDatabaseProductName());
            cached = product != null && product.toLowerCase(Locale.ROOT).contains("postgresql");
            advisoryLocks = cached;
        }
        return cached;
    }
}
