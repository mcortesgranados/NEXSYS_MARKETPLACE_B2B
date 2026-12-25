package com.nexsys.marketplace.shared.idempotency.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/** Clave primaria compuesta (tenant_id, key) del registro de idempotencia. */
@Embeddable
public class IdempotencyKey implements Serializable {

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "`key`", nullable = false, updatable = false, length = 64)
    private String key;

    protected IdempotencyKey() {
    }

    public IdempotencyKey(UUID tenantId, String key) {
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.key = Objects.requireNonNull(key, "key");
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public String getKey() {
        return key;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof IdempotencyKey that)) {
            return false;
        }
        return tenantId.equals(that.tenantId) && key.equals(that.key);
    }

    @Override
    public int hashCode() {
        return Objects.hash(tenantId, key);
    }
}
