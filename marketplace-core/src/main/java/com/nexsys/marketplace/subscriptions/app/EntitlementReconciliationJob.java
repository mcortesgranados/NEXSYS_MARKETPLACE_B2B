package com.nexsys.marketplace.subscriptions.app;

import com.nexsys.marketplace.shared.outbox.app.OutboxWriter;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import com.nexsys.marketplace.subscriptions.domain.ManufacturerProvisioningPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Job reconcile-entitlements (WF-35): diario, en lotes de 1000 con cursor por {@code id}, contrasta las
 * suscripciones ACTIVE con lo que observa el fabricante y emite {@code ReconciliationMismatch} con la
 * evidencia ({@code subscriptionId}, {@code expectedSeats}, {@code observedSeats}, {@code source},
 * {@code observedAt}). Si el fabricante no reporta observacion, no inventa discrepancia.
 */
@Component
public class EntitlementReconciliationJob {

    private static final Logger log = LoggerFactory.getLogger(EntitlementReconciliationJob.class);
    static final int BATCH = 1000;

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final ManufacturerProvisioningPort manufacturer;
    private final OutboxWriter outboxWriter;
    private final Clock clock;

    public EntitlementReconciliationJob(JdbcTemplate jdbc, TransactionTemplate transactions,
                                        ManufacturerProvisioningPort manufacturer, OutboxWriter outboxWriter,
                                        Clock clock) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.manufacturer = manufacturer;
        this.outboxWriter = outboxWriter;
        this.clock = clock;
    }

    @Scheduled(cron = "${nexsys.subscriptions.reconcile-cron:0 15 2 * * *}")
    public void run() {
        runOnce(clock.instant());
    }

    public int runOnce(Instant now) {
        int mismatches = 0;
        try {
            for (UUID tenantId : jdbc.queryForList("select subscription_tenants()", UUID.class)) {
                try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenantId)) {
                    mismatches += reconcileTenant(tenantId, now);
                }
            }
        } catch (RuntimeException error) {
            log.warn("reconcile-entitlements no pudo ejecutarse: {}", error.getMessage());
        }
        return mismatches;
    }

    private int reconcileTenant(UUID tenantId, Instant now) {
        int mismatches = 0;
        UUID cursor = new UUID(0L, 0L);
        while (true) {
            final UUID from = cursor;
            List<Map<String, Object>> rows = transactions.execute(status -> jdbc.queryForList(
                    "select id, manufacturer_subscription_id, quantity from subscription "
                            + "where status = 'ACTIVE' and manufacturer_subscription_id is not null and id > ? "
                            + "order by id limit ?", from, BATCH));
            if (rows == null || rows.isEmpty()) {
                return mismatches;
            }
            for (Map<String, Object> row : rows) {
                cursor = (UUID) row.get("id");
                String manufacturerSubscriptionId = (String) row.get("manufacturer_subscription_id");
                int expected = ((Number) row.get("quantity")).intValue();
                Optional<ManufacturerProvisioningPort.ObservedEntitlement> observed =
                        manufacturer.observe(manufacturerSubscriptionId);
                if (observed.isEmpty() || observed.get().seats() == expected) {
                    continue;
                }
                mismatches++;
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("subscriptionId", cursor.toString());
                payload.put("expectedSeats", expected);
                payload.put("observedSeats", observed.get().seats());
                payload.put("source", observed.get().source());
                payload.put("observedAt", observed.get().observedAt().toString());
                UUID subscriptionId = cursor;
                transactions.executeWithoutResult(status -> outboxWriter.append(tenantId, "Subscription",
                        subscriptionId, "ReconciliationMismatch", 1, payload));
            }
        }
    }
}
