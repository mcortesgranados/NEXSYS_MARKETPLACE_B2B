package com.nexsys.marketplace.billing.app;

import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;

/** Job invoice-overdue: marca las facturas vencidas con saldo, por tenant y de forma idempotente. */
@Component
public class InvoiceOverdueJob {

    private static final Logger log = LoggerFactory.getLogger(InvoiceOverdueJob.class);

    private final InvoiceService invoiceService;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public InvoiceOverdueJob(InvoiceService invoiceService, JdbcTemplate jdbc, Clock clock) {
        this.invoiceService = invoiceService;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Scheduled(cron = "${nexsys.billing.overdue-cron:0 20 2 * * *}")
    public void run() {
        LocalDate today = LocalDate.now(clock);
        int changed = 0;
        try {
            for (UUID tenantId : jdbc.queryForList("select invoice_tenants()", UUID.class)) {
                try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenantId)) {
                    changed += invoiceService.markOverdue(tenantId, today);
                }
            }
        } catch (RuntimeException error) {
            log.warn("invoice-overdue no pudo ejecutarse: {}", error.getMessage());
            return;
        }
        if (changed > 0) {
            log.info("invoice-overdue marco {} facturas", changed);
        }
    }
}
