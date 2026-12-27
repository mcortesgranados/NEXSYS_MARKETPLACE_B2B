package com.nexsys.marketplace.inventory.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Promesa de disponibilidad observada (WF-21): ATP de un SKU en un nodo con {@code lead_time_days},
 * {@code backorder_allowed}, {@code source} y {@code observed_at} obligatorio: el servicio nunca
 * devuelve ATP sin una observacion registrada.
 */
@Entity
@Table(name = "availability_promise")
public class AvailabilityPromise {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "sku_id", nullable = false, updatable = false)
    private UUID skuId;

    @Column(name = "node_id", nullable = false, updatable = false)
    private UUID nodeId;

    @Column(nullable = false)
    private int atp;

    @Column(name = "lead_time_days", nullable = false)
    private int leadTimeDays;

    @Column(name = "backorder_allowed", nullable = false)
    private boolean backorderAllowed;

    @Column(nullable = false, length = 32)
    private String source;

    @Column(name = "observed_at", nullable = false)
    private Instant observedAt;

    protected AvailabilityPromise() {
    }

    public static AvailabilityPromise observe(UUID tenantId, UUID skuId, UUID nodeId, int atp, int leadTimeDays,
                                              boolean backorderAllowed, String source, Instant observedAt) {
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(skuId, "skuId");
        Objects.requireNonNull(nodeId, "nodeId");
        Objects.requireNonNull(observedAt, "observedAt");
        if (atp < 0 || leadTimeDays < 0) {
            throw new IllegalArgumentException("atp y leadTimeDays no pueden ser negativos");
        }
        if (source == null || source.isBlank()) {
            throw new IllegalArgumentException("source de la observacion obligatorio");
        }
        AvailabilityPromise promise = new AvailabilityPromise();
        promise.id = UUID.randomUUID();
        promise.tenantId = tenantId;
        promise.skuId = skuId;
        promise.nodeId = nodeId;
        promise.atp = atp;
        promise.leadTimeDays = leadTimeDays;
        promise.backorderAllowed = backorderAllowed;
        promise.source = source.trim();
        promise.observedAt = observedAt;
        return promise;
    }

    /** Nueva observacion sobre la misma fila (sku + nodo). */
    public void reobserve(int atp, int leadTimeDays, boolean backorderAllowed, String source, Instant observedAt) {
        if (atp < 0 || leadTimeDays < 0) {
            throw new IllegalArgumentException("atp y leadTimeDays no pueden ser negativos");
        }
        this.atp = atp;
        this.leadTimeDays = leadTimeDays;
        this.backorderAllowed = backorderAllowed;
        this.source = source.trim();
        this.observedAt = observedAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getSkuId() {
        return skuId;
    }

    public UUID getNodeId() {
        return nodeId;
    }

    public int getAtp() {
        return atp;
    }

    public int getLeadTimeDays() {
        return leadTimeDays;
    }

    public boolean isBackorderAllowed() {
        return backorderAllowed;
    }

    public String getSource() {
        return source;
    }

    public Instant getObservedAt() {
        return observedAt;
    }
}
