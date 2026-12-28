package com.nexsys.marketplace.subscriptions.app;

import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Job renewal-due (WF-36): diario 06:00. Por cada tenant crea la renovacion de las suscripciones
 * ACTIVE con {@code auto_renew} que vencen dentro de 30 dias y emite {@code RenewalDue} una sola vez
 * por {@code (suscripcion, dueDate)}.
 */
@Component
public class RenewalDueJob {

    private static final Logger log = LoggerFactory.getLogger(RenewalDueJob.class);
    static final int BATCH = 500;

    private final RenewalService renewalService;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public RenewalDueJob(RenewalService renewalService, JdbcTemplate jdbc, Clock clock) {
        this.renewalService = renewalService;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Scheduled(cron = "${nexsys.subscriptions.renewal-due-cron:0 0 6 * * *}")
    public void run() {
        runOnce(LocalDate.now(clock));
    }

    /** Ejecucion sobre una fecha dada (permite a las pruebas fijar el dia sin tocar el reloj). */
    public int runOnce(LocalDate today) {
        int created = 0;
        try {
            for (UUID tenantId : jdbc.queryForList("select subscription_tenants()", UUID.class)) {
                try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenantId)) {
                    created += renewalService.scheduleDue(today, BATCH);
                }
            }
        } catch (RuntimeException error) {
            log.warn("renewal-due no pudo ejecutarse: {}", error.getMessage());
            return created;
        }
        if (created > 0) {
            log.info("renewal-due creo {} renovaciones", created);
        }
        return created;
    }
}
