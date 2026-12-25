package com.nexsys.marketplace.support;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WF-03 sobre PostgreSQL real: la base es la ultima defensa (PK compuesta, secuencia unica, append-only)
 * y el outbox distingue eventos de tenant de eventos de plataforma.
 */
class OutboxSchemaTest extends AbstractPostgresTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transactions;

    @Test
    void la_pk_compuesta_de_idempotencia_rechaza_el_duplicado() {
        UUID tenantId = crearTenant("IDEMP");
        String key = "idem-" + UUID.randomUUID().toString().substring(0, 20);
        String insert = """
                INSERT INTO idempotency_record (tenant_id, key, operation, request_hash, status, response_status, expires_at)
                VALUES (?, ?, 'POST /api/v1/orders', ?, 'COMPLETED', 201, now() + interval '1 day')
                """;

        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
            usarTenant(tenantId);
            jdbc.update(insert, tenantId, key, "a".repeat(64));
            jdbc.update(insert, tenantId, key, "a".repeat(64));
        }))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("pk_idempotency_record");
    }

    @Test
    void la_secuencia_de_auditoria_es_unica_por_tenant_y_la_tabla_es_append_only() {
        UUID tenantId = crearTenant("AUDIT");
        String insert = """
                INSERT INTO audit_event (id, tenant_id, action, resource_type, occurred_at, sequence, hash)
                VALUES (?, ?, 'DiscountApproved', 'Quote', now(), ?, ?)
                """;

        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
            usarTenant(tenantId);
            jdbc.update(insert, UUID.randomUUID(), tenantId, 1L, "h1");
            jdbc.update(insert, UUID.randomUUID(), tenantId, 1L, "h1");
        }))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("uk_audit_tenant_sequence");

        UUID eventId = UUID.randomUUID();
        transactions.executeWithoutResult(status -> {
            usarTenant(tenantId);
            jdbc.update(insert, eventId, tenantId, 7L, "h7");
        });

        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
            usarTenant(tenantId);
            jdbc.update("UPDATE audit_event SET action = 'otra' WHERE id = ?", eventId);
        })).hasMessageContaining("append-only");
    }

    @Test
    void el_outbox_acepta_tenant_null_solo_para_eventos_de_plataforma_escritos_por_el_rol_administrativo() throws Exception {
        // El rol de la aplicacion no puede escribir filas sin tenant: la politica RLS lo impide.
        assertThatThrownBy(() -> transactions.executeWithoutResult(status ->
                jdbc.update("""
                        INSERT INTO outbox_event (id, tenant_id, aggregate_type, aggregate_id, aggregate_version, event_type, payload, occurred_at, status)
                        VALUES (?, NULL, 'Platform', ?, 1, 'PlatformAudit', '{}'::jsonb, now(), 'PENDING')
                        """, UUID.randomUUID(), UUID.randomUUID())))
                .isInstanceOf(DataAccessException.class)
                .hasStackTraceContaining("row-level security");

        // El rol administrativo (migraciones / jobs de plataforma) si puede registrar el evento de plataforma.
        UUID eventId = UUID.randomUUID();
        try (Connection admin = adminConnection();
             PreparedStatement statement = admin.prepareStatement("""
                     INSERT INTO outbox_event (id, tenant_id, aggregate_type, aggregate_id, aggregate_version, event_type, payload, occurred_at, status)
                     VALUES (?, NULL, 'Platform', ?, 1, 'PlatformAudit', '{}'::jsonb, now(), 'PENDING')
                     """)) {
            statement.setObject(1, eventId);
            statement.setObject(2, UUID.randomUUID());
            assertThat(statement.executeUpdate()).isEqualTo(1);
            try (Statement cleanup = admin.createStatement()) {
                cleanup.execute("DELETE FROM outbox_event WHERE id = '" + eventId + "'");
            }
        }
    }

    private void usarTenant(UUID tenantId) {
        jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
    }

    private UUID crearTenant(String codePrefix) {
        UUID tenantId = UUID.randomUUID();
        String code = (codePrefix + "-" + UUID.randomUUID().toString().substring(0, 6)).toUpperCase();
        transactions.executeWithoutResult(status -> {
            usarTenant(tenantId);
            jdbc.update("""
                    INSERT INTO tenant (id, code, name, type, status, currency, timezone, created_at)
                    VALUES (?, ?, 'Tenant de prueba', 'RESELLER', 'ACTIVE', 'COP', 'America/Bogota', now())
                    """, tenantId, code);
        });
        return tenantId;
    }
}
