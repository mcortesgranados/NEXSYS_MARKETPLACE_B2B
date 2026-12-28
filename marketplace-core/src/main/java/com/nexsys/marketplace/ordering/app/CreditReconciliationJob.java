package com.nexsys.marketplace.ordering.app;

import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Job reconcile-credit (WF-27): recorrido diario del libro de cupo de todos los tenants con cuenta.
 * Verifica que cada linea cuadre (sin saldos negativos ni disponible negativo). La conciliacion contra
 * el ERP llega con el marco de integracion (WF-40); hasta entonces el job audita la consistencia
 * interna del libro.
 */
@Component
public class CreditReconciliationJob {

    private static final Logger log = LoggerFactory.getLogger(CreditReconciliationJob.class);

    private final CreditService creditService;
    private final JdbcTemplate jdbc;

    public CreditReconciliationJob(CreditService creditService, JdbcTemplate jdbc) {
        this.creditService = creditService;
        this.jdbc = jdbc;
    }

    @Scheduled(cron = "${nexsys.credit.reconcile-cron:0 15 2 * * *}")
    public void run() {
        int checked = 0;
        try {
            for (UUID tenantId : jdbc.queryForList("select credit_tenants()", UUID.class)) {
                try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenantId)) {
                    checked += creditService.reconcile(tenantId);
                }
            }
        } catch (RuntimeException error) {
            log.warn("reconcile-credit no pudo ejecutarse: {}", error.getMessage());
            return;
        }
        if (checked > 0) {
            log.info("reconcile-credit reviso {} lineas de credito", checked);
        }
    }
}
