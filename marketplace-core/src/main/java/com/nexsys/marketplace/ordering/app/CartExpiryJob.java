package com.nexsys.marketplace.ordering.app;

import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** Job {@code expire-carts} (WF-22): cada 15 min vence los carritos ACTIVE caducados (lote 500) por tenant. */
@Component
public class CartExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(CartExpiryJob.class);
    static final int BATCH = 500;

    private final CartService carts;
    private final JdbcTemplate jdbc;

    public CartExpiryJob(CartService carts, JdbcTemplate jdbc) {
        this.carts = carts;
        this.jdbc = jdbc;
    }

    @Scheduled(cron = "${nexsys.cart.expiry-cron:0 */15 * * * *}")
    public void run() {
        int expired = 0;
        try {
            for (UUID tenantId : jdbc.queryForList("select cart_tenants()", UUID.class)) {
                try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenantId)) {
                    expired += carts.expireDue(BATCH);
                }
            }
        } catch (RuntimeException error) {
            log.warn("expire-carts no pudo ejecutarse: {}", error.getMessage());
            return;
        }
        if (expired > 0) {
            log.info("expire-carts vencio {} carritos", expired);
        }
    }
}
