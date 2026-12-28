package com.nexsys.marketplace.subscriptions.app;

import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Reintentos de aprovisionamiento (WF-37): cada 30 s busca suscripciones en {@code PROVISIONING}
 * cuyo backoff (1 s, 5 s, 30 s, 2 min, 10 min) ya vencio y reemite {@code ProvisioningRequested}.
 */
@Component
public class ProvisioningRetryJob {

    private static final Logger log = LoggerFactory.getLogger(ProvisioningRetryJob.class);
    static final int BATCH = 500;

    private final SubscriptionService subscriptionService;
    private final JdbcTemplate jdbc;

    public ProvisioningRetryJob(SubscriptionService subscriptionService, JdbcTemplate jdbc) {
        this.subscriptionService = subscriptionService;
        this.jdbc = jdbc;
    }

    @Scheduled(fixedDelayString = "${nexsys.subscriptions.provisioning-retry-ms:30000}")
    public void run() {
        int reemitted = 0;
        try {
            for (UUID tenantId : jdbc.queryForList("select subscription_tenants()", UUID.class)) {
                try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenantId)) {
                    reemitted += subscriptionService.reemitDueProvisioning(BATCH);
                }
            }
        } catch (RuntimeException error) {
            log.warn("provisioning-retry no pudo ejecutarse: {}", error.getMessage());
            return;
        }
        if (reemitted > 0) {
            log.info("provisioning-retry reemitio {} solicitudes de aprovisionamiento", reemitted);
        }
    }
}
