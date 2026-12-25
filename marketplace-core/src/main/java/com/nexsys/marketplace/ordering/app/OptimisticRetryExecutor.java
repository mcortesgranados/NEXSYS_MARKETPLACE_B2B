package com.nexsys.marketplace.ordering.app;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.OptimisticLockException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Component;

import java.util.concurrent.ThreadLocalRandom;
import java.util.function.LongConsumer;
import java.util.function.Supplier;

/**
 * Reintento de comandos HTTP idempotentes ante conflicto de version (05 §2.2): se relee el agregado y
 * se reevalua el caso de uso completo hasta 3 veces con backoff de 20, 60 y 150 ms mas jitter; si el
 * conflicto persiste se responde {@code 409 CONCURRENT_MODIFICATION} con {@code Retry-After: 1}.
 *
 * <p>Solo se usa en comandos idempotentes (confirmar, cancelar). Un comando que crea efectos no se
 * reintenta a ciegas: para eso esta la idempotencia HTTP (WF-29).</p>
 */
@Component
public class OptimisticRetryExecutor {

    public static final int MAX_RETRIES = 3;
    static final long[] BACKOFF_MILLIS = {20L, 60L, 150L};
    static final int JITTER_MAX_MILLIS = 20;

    private final LongConsumer sleeper;

    @Autowired
    public OptimisticRetryExecutor() {
        this(OptimisticRetryExecutor::sleepUninterruptibly);
    }

    /** Constructor para pruebas: permite observar las esperas sin dormir. */
    OptimisticRetryExecutor(LongConsumer sleeper) {
        this.sleeper = sleeper;
    }

    public <T> T execute(Supplier<T> action) {
        int retry = 0;
        while (true) {
            try {
                return action.get();
            } catch (OptimisticLockingFailureException | OptimisticLockException conflict) {
                if (retry >= MAX_RETRIES) {
                    throw new DomainException(ErrorCode.CONCURRENT_MODIFICATION,
                            "El recurso fue modificado por otra solicitud; reintente con la version vigente");
                }
                long delay = BACKOFF_MILLIS[retry] + ThreadLocalRandom.current().nextLong(JITTER_MAX_MILLIS);
                sleeper.accept(delay);
                retry++;
            }
        }
    }

    private static void sleepUninterruptibly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
