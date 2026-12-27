package com.nexsys.marketplace.ordering.app;

import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** Job expire-quotes (WF-24): cada 15 min vence las cotizaciones vivas con vigencia pasada (lote 500). */
@Component
public class QuoteExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(QuoteExpiryJob.class);
    static final int BATCH = 500;

    private final QuoteLifecycleService lifecycle;
    private final JdbcTemplate jdbc;

    public QuoteExpiryJob(QuoteLifecycleService lifecycle, JdbcTemplate jdbc) {
        this.lifecycle = lifecycle;
        this.jdbc = jdbc;
    }

    @Scheduled(cron = "${nexsys.quote.expiry-cron:0 */15 * * * *}")
    public void run() {
        int expired = 0;
        try {
            for (UUID tenantId : jdbc.queryForList("select quote_tenants()", UUID.class)) {
                try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenantId)) {
                    expired += lifecycle.expireDue(BATCH);
                }
            }
        } catch (RuntimeException error) {
            log.warn("expire-quotes no pudo ejecutarse: {}", error.getMessage());
            return;
        }
        if (expired > 0) {
            log.info("expire-quotes vencio {} cotizaciones", expired);
        }
    }
}
