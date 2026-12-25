package com.nexsys.marketplace.shared.api;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Cubo de fichas en memoria (WF-13). Cada clave tiene {@code capacity} fichas y se repone a
 * {@code refillPerSecond} fichas por segundo; consumir una peticion gasta una ficha. Cuando no hay
 * ficha, {@link #tryAcquire(String)} devuelve los segundos que faltan para la siguiente (redondeados
 * hacia arriba, minimo 1) y la peticion no se atiende.
 *
 * <p>El reloj es inyectable ({@code System.nanoTime} por defecto) para probar la reposicion sin dormir.
 * Si el mapa supera {@code maxBuckets} se descartan los cubos inactivos de los ultimos 10 minutos.</p>
 */
public class TokenBucketRateLimiter {

    private static final long IDLE_NANOS = 600L * 1_000_000_000L;

    private final double capacity;
    private final double refillPerSecond;
    private final int maxBuckets;
    private final LongSupplier nanoClock;
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();

    public TokenBucketRateLimiter(int capacity, double refillPerSecond, int maxBuckets) {
        this(capacity, refillPerSecond, maxBuckets, System::nanoTime);
    }

    public TokenBucketRateLimiter(int capacity, double refillPerSecond, int maxBuckets, LongSupplier nanoClock) {
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity debe ser al menos 1");
        }
        if (!(refillPerSecond > 0.0d)) {
            throw new IllegalArgumentException("refillPerSecond debe ser mayor que 0");
        }
        if (maxBuckets < 1) {
            throw new IllegalArgumentException("maxBuckets debe ser al menos 1");
        }
        this.capacity = capacity;
        this.refillPerSecond = refillPerSecond;
        this.maxBuckets = maxBuckets;
        this.nanoClock = nanoClock;
    }

    /** @return {@code 0} si la peticion se concede; si no, segundos (>= 1) hasta la siguiente ficha. */
    public long tryAcquire(String key) {
        long now = nanoClock.getAsLong();
        if (buckets.size() > maxBuckets) {
            buckets.entrySet().removeIf(entry -> now - entry.getValue().lastNanos > IDLE_NANOS);
        }
        Bucket bucket = buckets.computeIfAbsent(key, ignored -> new Bucket(capacity, now));
        synchronized (bucket) {
            double elapsedSeconds = Math.max(0L, now - bucket.lastNanos) / 1_000_000_000.0d;
            bucket.tokens = Math.min(capacity, bucket.tokens + elapsedSeconds * refillPerSecond);
            bucket.lastNanos = now;
            if (bucket.tokens >= 1.0d) {
                bucket.tokens -= 1.0d;
                return 0L;
            }
            double missing = 1.0d - bucket.tokens;
            long seconds = (long) Math.ceil(missing / refillPerSecond);
            return Math.max(1L, seconds);
        }
    }

    /** Claves activas (para diagnostico y pruebas). */
    public int trackedKeys() {
        return buckets.size();
    }

    private static final class Bucket {

        private double tokens;
        private long lastNanos;

        private Bucket(double tokens, long lastNanos) {
            this.tokens = tokens;
            this.lastNanos = lastNanos;
        }
    }
}
