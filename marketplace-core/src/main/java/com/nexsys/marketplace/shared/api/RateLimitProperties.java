package com.nexsys.marketplace.shared.api;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Limite de tasa por token/tenant y endpoint (WF-13, 05 §7.2): cubo de fichas en memoria por
 * {@code tenant + sujeto + metodo + ruta}. {@code capacity} es el rafagas permitido y
 * {@code refillPerSecond} la reposicion; al agotarse se responde {@code 429 TOO_MANY_REQUESTS} con
 * {@code Retry-After}. Es local al proceso: el limite distribuido (Redis) queda para E14.
 */
@Component
@ConfigurationProperties(prefix = "nexsys.rate-limit")
public class RateLimitProperties {

    private boolean enabled = true;
    private int capacity = 120;
    private double refillPerSecond = 20.0d;
    private int maxBuckets = 10_000;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public int getCapacity() {
        return capacity;
    }

    public void setCapacity(int capacity) {
        this.capacity = capacity;
    }

    public double getRefillPerSecond() {
        return refillPerSecond;
    }

    public void setRefillPerSecond(double refillPerSecond) {
        this.refillPerSecond = refillPerSecond;
    }

    public int getMaxBuckets() {
        return maxBuckets;
    }

    public void setMaxBuckets(int maxBuckets) {
        this.maxBuckets = maxBuckets;
    }
}
