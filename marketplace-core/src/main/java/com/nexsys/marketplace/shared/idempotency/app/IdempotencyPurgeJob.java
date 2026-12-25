package com.nexsys.marketplace.shared.idempotency.app;

import com.nexsys.marketplace.shared.idempotency.domain.IdempotencyRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Job {@code purge-idempotency} (05 §5.3): diario, en lotes de 5000, borra los registros con
 * {@code expires_at < now()}. La purga cruza tenants y usa la funcion SQL {@code SECURITY DEFINER}
 * {@code purge_expired_idempotency} (V14), porque el rol de aplicacion no ve filas de otros tenants por
 * RLS. Es idempotente: repetirla no borra nada nuevo.
 */
@Component
public class IdempotencyPurgeJob {

    public static final int BATCH_SIZE = 5000;
    private static final Logger log = LoggerFactory.getLogger(IdempotencyPurgeJob.class);

    private final IdempotencyRepository repository;

    public IdempotencyPurgeJob(IdempotencyRepository repository) {
        this.repository = repository;
    }

    @Scheduled(cron = "${nexsys.jobs.purge-idempotency.cron:0 30 3 * * *}")
    public void scheduledPurge() {
        int deleted = purgeExpired();
        if (deleted > 0) {
            log.info("purge-idempotency: {} registros caducados eliminados", deleted);
        }
    }

    /** Purga los caducados por lotes hasta agotarlos; devuelve el total eliminado. */
    public int purgeExpired() {
        int total = 0;
        int deleted;
        do {
            deleted = repository.purgeExpired(Instant.now(), BATCH_SIZE);
            total += deleted;
        } while (deleted == BATCH_SIZE);
        return total;
    }
}
