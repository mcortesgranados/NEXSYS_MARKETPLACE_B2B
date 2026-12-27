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
 * Job {@code expire-reservations} (WF-21): cada 60 s recorre los tenants y vence las reservas HELD
 * caducadas en lotes de 500 con {@code FOR UPDATE SKIP LOCKED} (dos instancias no procesan la misma
 * reserva). El contador de vencidas se registra en el log (sin Micrometer/actuator en este corte).
 */
@Component
public class ReservationExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(ReservationExpiryJob.class);
    static final int BATCH = 500;

    private final StockReservationService reservations;
    private final JdbcTemplate jdbc;

    public ReservationExpiryJob(StockReservationService reservations, JdbcTemplate jdbc) {
        this.reservations = reservations;
        this.jdbc = jdbc;
    }

    @Scheduled(fixedDelayString = "${nexsys.inventory.expiry-job-ms:60000}",
            initialDelayString = "${nexsys.inventory.expiry-job-initial-ms:60000}")
    public void run() {
        int expired = 0;
        try {
            for (UUID tenantId : tenants()) {
                try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenantId)) {
                    expired += reservations.expireDue(BATCH);
                }
            }
        } catch (RuntimeException error) {
            log.warn("expire-reservations no pudo ejecutarse: {}", error.getMessage());
            return;
        }
        if (expired > 0) {
            log.info("expire-reservations vencio {} reservas", expired);
        }
    }

    private List<UUID> tenants() {
        return jdbc.queryForList("select inventory_tenants()", UUID.class);
    }
}
