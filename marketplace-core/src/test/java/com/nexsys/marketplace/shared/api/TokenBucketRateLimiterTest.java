package com.nexsys.marketplace.shared.api;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** WF-13: cubo de fichas del limite de tasa (capacidad, reposicion y tiempo de espera). */
class TokenBucketRateLimiterTest {

    private static final long SECOND = 1_000_000_000L;

    @Test
    void agota_la_rafaga_y_devuelve_los_segundos_hasta_la_siguiente_ficha() {
        AtomicLong clock = new AtomicLong(0L);
        TokenBucketRateLimiter limiter = new TokenBucketRateLimiter(2, 1.0d, 100, clock::get);

        assertThat(limiter.tryAcquire("tenant|subject|GET /api/v1/order")).isZero();
        assertThat(limiter.tryAcquire("tenant|subject|GET /api/v1/order")).isZero();
        // Tercera peticion inmediata: sin fichas, falta 1 ficha y se repone 1 por segundo.
        assertThat(limiter.tryAcquire("tenant|subject|GET /api/v1/order")).isEqualTo(1L);

        clock.addAndGet(SECOND);
        assertThat(limiter.tryAcquire("tenant|subject|GET /api/v1/order")).isZero();
        assertThat(limiter.tryAcquire("tenant|subject|GET /api/v1/order")).isEqualTo(1L);
    }

    @Test
    void cada_clave_y_cada_endpoint_tienen_su_propio_cubo() {
        AtomicLong clock = new AtomicLong(0L);
        TokenBucketRateLimiter limiter = new TokenBucketRateLimiter(1, 0.5d, 100, clock::get);

        assertThat(limiter.tryAcquire("tenantA|u1|POST /api/v1/orders")).isZero();
        // Mismo sujeto, otro endpoint: cubo distinto.
        assertThat(limiter.tryAcquire("tenantA|u1|GET /api/v1/orders/1")).isZero();
        // Otro tenant, mismo endpoint: cubo distinto.
        assertThat(limiter.tryAcquire("tenantB|u1|POST /api/v1/orders")).isZero();
        // El primero sigue agotado y tarda 2 s en reponer media ficha por segundo.
        assertThat(limiter.tryAcquire("tenantA|u1|POST /api/v1/orders")).isEqualTo(2L);
        assertThat(limiter.trackedKeys()).isEqualTo(3);
    }

    @Test
    void la_reposicion_no_supera_la_capacidad_y_los_parametros_se_validan() {
        AtomicLong clock = new AtomicLong(0L);
        TokenBucketRateLimiter limiter = new TokenBucketRateLimiter(2, 10.0d, 100, clock::get);
        limiter.tryAcquire("k");
        limiter.tryAcquire("k");

        clock.addAndGet(60 * SECOND);
        assertThat(limiter.tryAcquire("k")).isZero();
        assertThat(limiter.tryAcquire("k")).isZero();
        assertThat(limiter.tryAcquire("k")).isEqualTo(1L);

        assertThatThrownBy(() -> new TokenBucketRateLimiter(0, 1.0d, 10)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TokenBucketRateLimiter(1, 0.0d, 10)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TokenBucketRateLimiter(1, 1.0d, 0)).isInstanceOf(IllegalArgumentException.class);
    }
}
