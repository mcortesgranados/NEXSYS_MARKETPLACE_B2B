package com.nexsys.marketplace.inventory.app;

import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/**
 * Job {@code reconcile-stock} (WF-21): diario, por tenant, compara {@code stock_item.on_hand} con la suma
 * de {@code stock_movement}; cada discrepancia se corrige con un ADJUST auditado y emite
 * {@code ReconciliationMismatch} por el outbox.
 */
@Component
public class StockReconciliationJob {

    private static final Logger log = LoggerFactory.getLogger(StockReconciliationJob.class);

    private final InventoryService inventory;
    private final JdbcTemplate jdbc;

    public StockReconciliationJob(InventoryService inventory, JdbcTemplate jdbc) {
        this.inventory = inventory;
        this.jdbc = jdbc;
    }

    @Scheduled(cron = "${nexsys.inventory.reconcile-cron:0 15 3 * * *}")
    public void run() {
        int mismatches = 0;
        try {
            for (UUID tenantId : jdbc.queryForList("select inventory_tenants()", UUID.class)) {
                try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenantId)) {
                    mismatches += inventory.reconcile(tenantId);
                }
            }
        } catch (RuntimeException error) {
            log.warn("reconcile-stock no pudo ejecutarse: {}", error.getMessage());
            return;
        }
        if (mismatches > 0) {
            log.warn("reconcile-stock corrigio {} discrepancias de stock", mismatches);
        }
    }
}
