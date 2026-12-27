package com.nexsys.marketplace.inventory.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Stock de un SKU en un nodo (WF-19): {@code on_hand}, {@code reserved}, {@code allocated} y
 * {@code safety_stock} con la invariante {@code on_hand >= reserved + allocated + safety_stock} (nunca
 * negativo: no se sobrevende). {@code @Version} detecta edicion concurrente con lectura previa; la
 * reserva de WF-20 usa ademas un {@code UPDATE} condicional sin lectura previa.
 */
@Entity
@Table(name = "stock_item")
public class StockItem {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "node_id", nullable = false, updatable = false)
    private UUID nodeId;

    @Column(name = "sku_id", nullable = false, updatable = false)
    private UUID skuId;

    @Column(name = "on_hand", nullable = false)
    private int onHand;

    @Column(nullable = false)
    private int reserved;

    @Column(nullable = false)
    private int allocated;

    @Column(name = "safety_stock", nullable = false)
    private int safetyStock;

    @Version
    private long version;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected StockItem() {
    }

    public static StockItem create(UUID tenantId, UUID nodeId, UUID skuId, int safetyStock) {
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(nodeId, "nodeId");
        Objects.requireNonNull(skuId, "skuId");
        if (safetyStock < 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "safetyStock no puede ser negativo");
        }
        StockItem item = new StockItem();
        item.id = UUID.randomUUID();
        item.tenantId = tenantId;
        item.nodeId = nodeId;
        item.skuId = skuId;
        item.safetyStock = safetyStock;
        item.updatedAt = Instant.now();
        return item;
    }

    /** Disponible para vender: {@code on_hand - reserved - allocated - safety_stock} (>= 0 por CHECK). */
    public int atp() {
        return onHand - reserved - allocated - safetyStock;
    }

    public void receive(int quantity) {
        if (quantity <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La entrada debe ser positiva");
        }
        this.onHand += quantity;
        this.updatedAt = Instant.now();
    }

    public void outbound(int quantity) {
        if (quantity <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La salida debe ser positiva");
        }
        requireNotOversold(onHand - quantity);
        this.onHand -= quantity;
        this.updatedAt = Instant.now();
    }

    public void adjust(int delta, String reason) {
        if (delta == 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El ajuste no puede ser cero");
        }
        if (reason == null || reason.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El ajuste exige motivo");
        }
        requireNotOversold(onHand + delta);
        this.onHand += delta;
        this.updatedAt = Instant.now();
    }

    public void setSafetyStock(int safetyStock) {
        if (safetyStock < 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "safetyStock no puede ser negativo");
        }
        requireNotOversold(onHand);
        this.safetyStock = safetyStock;
        this.updatedAt = Instant.now();
    }

    private void requireNotOversold(int newOnHand) {
        if (newOnHand < 0 || newOnHand < reserved + allocated + safetyStock) {
            throw new DomainException(ErrorCode.INSUFFICIENT_STOCK,
                    "El movimiento deja on_hand por debajo de reserved + allocated + safety_stock");
        }
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getNodeId() {
        return nodeId;
    }

    public UUID getSkuId() {
        return skuId;
    }

    public int getOnHand() {
        return onHand;
    }

    public int getReserved() {
        return reserved;
    }

    public int getAllocated() {
        return allocated;
    }

    public int getSafetyStock() {
        return safetyStock;
    }

    public long getVersion() {
        return version;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
