package com.nexsys.marketplace.audit.api;

import com.nexsys.marketplace.audit.app.AuditChainVerifier;
import com.nexsys.marketplace.audit.domain.AuditVerification;
import com.nexsys.marketplace.shared.audit.AuditRecord;
import com.nexsys.marketplace.shared.audit.AuditRecorder;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import com.nexsys.marketplace.support.AbstractPostgresTest;
import com.nexsys.marketplace.tenancy.app.CreateTenantRequest;
import com.nexsys.marketplace.tenancy.app.TenantService;
import com.nexsys.marketplace.tenancy.domain.TenantType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Connection;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WF-14 sobre PostgreSQL real con RLS: 20 append concurrentes del mismo tenant no dejan huecos ni
 * bifurcan la cadena; los triggers de V2/V8_2 rechazan UPDATE, DELETE y rebobinar la cabeza; un UPDATE
 * directo con el trigger desactivado (rol con privilegios de DBA) rompe la verificacion; y la funcion
 * {@code tenants_with_audit_events()} alimenta el job diario.
 */
class AuditChainPostgresTest extends AbstractPostgresTest {

    @Autowired
    private AuditRecorder auditRecorder;

    @Autowired
    private AuditChainVerifier verifier;

    @Autowired
    private TenantService tenantService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transactions;

    @Test
    void veinte_append_concurrentes_no_dejan_huecos_ni_bifurcan_la_cadena() throws Exception {
        UUID tenant = crearTenant();
        UUID actor = UUID.randomUUID();
        int events = 20;

        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Future<?>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < events; i++) {
                int index = i;
                futures.add(pool.submit(() -> {
                    try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenant)) {
                        auditRecorder.record(new AuditRecord("ConcurrentEvent", "AuditProbe", null, actor,
                                Map.of("i", index)));
                    }
                }));
            }
            for (Future<?> future : futures) {
                future.get(60, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(contar(tenant, "select count(*) from audit_event where tenant_id = ? and action = 'ConcurrentEvent'"))
                .isEqualTo(events);
        assertThat(contar(tenant, "select count(distinct sequence) from audit_event where tenant_id = ? and action = 'ConcurrentEvent'"))
                .isEqualTo(events);
        assertThat(contar(tenant, "select min(sequence) from audit_event where tenant_id = ? and action = 'ConcurrentEvent'"))
                .isEqualTo(1);
        assertThat(contar(tenant, "select max(sequence) from audit_event where tenant_id = ? and action = 'ConcurrentEvent'"))
                .isEqualTo(events);

        // Cada evento enlaza con el hash del anterior y la cabeza apunta al ultimo.
        List<Map<String, Object>> chain = enTenant(tenant, () -> jdbc.queryForList("""
                select sequence, previous_hash, hash from audit_event
                where tenant_id = ? and action = 'ConcurrentEvent' order by sequence
                """, tenant));
        for (int i = 1; i < chain.size(); i++) {
            assertThat(chain.get(i).get("previous_hash")).isEqualTo(chain.get(i - 1).get("hash"));
        }
        Map<String, Object> head = enTenant(tenant, () -> jdbc.queryForMap(
                "select last_sequence, last_hash from audit_chain_head where tenant_id = ?", tenant));
        assertThat(((Number) head.get("last_sequence")).longValue()).isEqualTo(events);
        assertThat(head.get("last_hash")).isEqualTo(chain.get(chain.size() - 1).get("hash"));

        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenant)) {
            AuditVerification verification = verifier.verify(tenant);
            assertThat(verification.valid()).isTrue();
            assertThat(verification.events()).isEqualTo(events);
            assertThat(verification.lastSequence()).isEqualTo(events);
            assertThat(verification.headSequence()).isEqualTo(events);
            assertThat(verification.reason()).isEqualTo(AuditVerification.OK);
        }
    }

    @Test
    void los_triggers_impiden_update_delete_y_rebobinar_la_cabeza() {
        UUID tenant = crearTenant();
        append(tenant, "Primero");
        append(tenant, "Segundo");

        assertRejected(tenant, "update audit_event set action = 'X' where tenant_id = ? and sequence = 1", tenant);
        assertRejected(tenant, "delete from audit_event where tenant_id = ? and sequence = 1", tenant);
        assertRejected(tenant, "update audit_chain_head set last_sequence = last_sequence - 1 where tenant_id = ?", tenant);
        assertRejected(tenant, "delete from audit_chain_head where tenant_id = ?", tenant);

        assertThat(contar(tenant, "select last_sequence from audit_chain_head where tenant_id = ?")).isEqualTo(2);
    }

    @Test
    void un_update_directo_con_el_trigger_desactivado_rompe_la_verificacion() throws Exception {
        UUID tenant = crearTenant();
        append(tenant, "Primero");
        append(tenant, "Segundo");

        // Simula a alguien con privilegios de DBA (rol administrador, que es el dueño de la tabla) que
        // apaga el trigger append-only y edita una fila. El rol de aplicacion no puede hacerlo.
        try (Connection admin = adminConnection(); Statement statement = admin.createStatement()) {
            statement.execute("ALTER TABLE audit_event DISABLE TRIGGER trg_audit_event_append_only");
            try {
                statement.executeUpdate("update audit_event set action = 'Manipulado' where tenant_id = '"
                        + tenant + "' and sequence = 2");
            } finally {
                statement.execute("ALTER TABLE audit_event ENABLE TRIGGER trg_audit_event_append_only");
            }
        }

        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenant)) {
            AuditVerification verification = verifier.verify(tenant);
            assertThat(verification.valid()).isFalse();
            assertThat(verification.reason()).isEqualTo(AuditVerification.HASH_MISMATCH);
            assertThat(verification.brokenSequence()).isEqualTo(2L);
            assertThat(verification.events()).isEqualTo(1L);
        }
    }

    @Test
    void la_funcion_de_tenants_para_el_job_diario_devuelve_los_tenants_con_eventos() {
        UUID tenant = crearTenant();
        append(tenant, "Visible");

        List<UUID> tenants = jdbc.queryForList("select tenant_id from tenants_with_audit_events()", UUID.class);

        assertThat(tenants).contains(tenant);
    }

    private void append(UUID tenant, String action) {
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenant)) {
            auditRecorder.record(new AuditRecord(action, "AuditProbe", null, UUID.randomUUID(), Map.of("k", action)));
        }
    }

    private UUID crearTenant() {
        String code = "AUD-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return tenantService.create(new CreateTenantRequest(
                code, "Tenant auditoria", TenantType.RESELLER, "COP", "America/Bogota")).id();
    }

    private int contar(UUID tenantId, String sql) {
        return enTenant(tenantId, () -> {
            Integer value = jdbc.queryForObject(sql, Integer.class, tenantId);
            return value == null ? 0 : value;
        });
    }

    private <T> T enTenant(UUID tenantId, java.util.function.Supplier<T> work) {
        return transactions.execute(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
            return work.get();
        });
    }

    private void assertRejected(UUID tenantId, String sql, Object... args) {
        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
            jdbc.update(sql, args);
        })).isInstanceOf(DataAccessException.class);
    }
}
