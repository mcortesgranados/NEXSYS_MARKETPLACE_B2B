package com.nexsys.marketplace.ordering.app;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Reintento ante conflicto de version (05 §2.2): 3 reintentos con backoff 20/60/150 ms + jitter y luego 409. */
class OptimisticRetryExecutorTest {

    @Test
    void reintenta_tres_veces_con_backoff_creciente_y_luego_responde_concurrent_modification() {
        List<Long> waits = new ArrayList<>();
        AtomicInteger attempts = new AtomicInteger();
        OptimisticRetryExecutor executor = new OptimisticRetryExecutor(waits::add);

        assertThatThrownBy(() -> executor.execute(() -> {
            attempts.incrementAndGet();
            throw new ObjectOptimisticLockingFailureException("SalesOrder", UUID.randomUUID());
        }))
                .isInstanceOf(DomainException.class)
                .satisfies(thrown -> {
                    DomainException domain = (DomainException) thrown;
                    assertThat(domain.errorCode()).isEqualTo(ErrorCode.CONCURRENT_MODIFICATION);
                    assertThat(domain.errorCode().httpStatus()).isEqualTo(409);
                    assertThat(domain.errorCode().retryAfterSeconds()).isEqualTo(1);
                });

        assertThat(attempts.get()).as("intento inicial + 3 reintentos").isEqualTo(4);
        assertThat(waits).hasSize(3);
        assertThat(waits.get(0)).isBetween(20L, 20L + OptimisticRetryExecutor.JITTER_MAX_MILLIS - 1);
        assertThat(waits.get(1)).isBetween(60L, 60L + OptimisticRetryExecutor.JITTER_MAX_MILLIS - 1);
        assertThat(waits.get(2)).isBetween(150L, 150L + OptimisticRetryExecutor.JITTER_MAX_MILLIS - 1);
    }

    @Test
    void si_un_reintento_funciona_devuelve_el_resultado() {
        List<Long> waits = new ArrayList<>();
        AtomicInteger attempts = new AtomicInteger();
        OptimisticRetryExecutor executor = new OptimisticRetryExecutor(waits::add);

        String result = executor.execute(() -> {
            if (attempts.incrementAndGet() < 3) {
                throw new ObjectOptimisticLockingFailureException("SalesOrder", UUID.randomUUID());
            }
            return "confirmada";
        });

        assertThat(result).isEqualTo("confirmada");
        assertThat(attempts.get()).isEqualTo(3);
        assertThat(waits).hasSize(2);
    }

    @Test
    void no_reintenta_errores_que_no_son_conflicto_de_version() {
        List<Long> waits = new ArrayList<>();
        AtomicInteger attempts = new AtomicInteger();
        OptimisticRetryExecutor executor = new OptimisticRetryExecutor(waits::add);

        assertThatThrownBy(() -> executor.execute(() -> {
            attempts.incrementAndGet();
            throw new IllegalStateException("error de negocio");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(attempts.get()).isEqualTo(1);
        assertThat(waits).isEmpty();
    }
}
