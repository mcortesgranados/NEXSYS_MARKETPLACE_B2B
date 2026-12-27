package com.nexsys.marketplace.ordering.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Carrito de un partner (WF-22): expira a las 72 h por defecto; un carrito EXPIRED rechaza nuevas lineas con 409. */
@Entity
@Table(name = "cart")
public class Cart {

    public static final Duration DEFAULT_TTL = Duration.ofHours(72);

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "partner_id", nullable = false, updatable = false)
    private UUID partnerId;

    @Column(name = "end_customer_id", updatable = false)
    private UUID endCustomerId;

    @Column(nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private CartStatus status;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Version
    private long version;

    protected Cart() {
    }

    public static Cart create(UUID tenantId, UUID partnerId, UUID endCustomerId, String currency, Instant now,
                              Duration ttl) {
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(partnerId, "partnerId");
        if (currency == null || currency.trim().length() != 3) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Moneda ISO-3 obligatoria");
        }
        Cart cart = new Cart();
        cart.id = UUID.randomUUID();
        cart.tenantId = tenantId;
        cart.partnerId = partnerId;
        cart.endCustomerId = endCustomerId;
        cart.currency = currency.trim().toUpperCase(java.util.Locale.ROOT);
        cart.status = CartStatus.ACTIVE;
        cart.createdAt = now;
        cart.expiresAt = now.plus(ttl);
        return cart;
    }

    public void requireActive(Instant now) {
        if (status == CartStatus.EXPIRED || (status == CartStatus.ACTIVE && expiresAt.isBefore(now))) {
            if (status == CartStatus.ACTIVE) {
                this.status = CartStatus.EXPIRED;
            }
            throw new DomainException(ErrorCode.CART_EXPIRED, "El carrito esta vencido");
        }
        if (status != CartStatus.ACTIVE) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "El carrito no esta ACTIVE (" + status + ")");
        }
    }

    public boolean expireIfDue(Instant now) {
        if (status == CartStatus.ACTIVE && expiresAt.isBefore(now)) {
            this.status = CartStatus.EXPIRED;
            return true;
        }
        return false;
    }

    public void markExpired() {
        this.status = CartStatus.EXPIRED;
    }

    /** El carrito se convirtio en cotizacion (WF-23); solo desde ACTIVE. */
    public void markConverted() {
        if (status != CartStatus.ACTIVE) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "Solo un carrito ACTIVE se convierte en cotizacion");
        }
        this.status = CartStatus.CONVERTED;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getPartnerId() {
        return partnerId;
    }

    public UUID getEndCustomerId() {
        return endCustomerId;
    }

    public String getCurrency() {
        return currency;
    }

    public CartStatus getStatus() {
        return status;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
