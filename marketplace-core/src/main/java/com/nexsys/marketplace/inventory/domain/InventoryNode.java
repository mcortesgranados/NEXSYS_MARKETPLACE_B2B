package com.nexsys.marketplace.inventory.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Nodo de inventario (WF-19): bodega, drop-ship, fabricante o virtual; menor {@code priority} = preferido. */
@Entity
@Table(name = "inventory_node")
public class InventoryNode {

    public enum NodeType {
        WAREHOUSE,
        DROP_SHIP,
        MANUFACTURER,
        VIRTUAL
    }

    public enum NodeStatus {
        ACTIVE,
        INACTIVE
    }

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(nullable = false, length = 32)
    private String code;

    @Column(nullable = false, length = 120)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private NodeType type;

    @Column(length = 2)
    private String country;

    @Column(nullable = false)
    private int priority;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private NodeStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected InventoryNode() {
    }

    public static InventoryNode create(UUID tenantId, String code, String name, NodeType type, String country,
                                       int priority) {
        Objects.requireNonNull(tenantId, "tenantId");
        if (code == null || code.isBlank() || code.trim().length() > 32) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "code del nodo obligatorio (<= 32)");
        }
        if (name == null || name.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "name del nodo obligatorio");
        }
        Objects.requireNonNull(type, "type");
        if (priority < 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "priority no puede ser negativa");
        }
        InventoryNode node = new InventoryNode();
        node.id = UUID.randomUUID();
        node.tenantId = tenantId;
        node.code = code.trim().toUpperCase(java.util.Locale.ROOT);
        node.name = name.trim();
        node.type = type;
        node.country = country == null || country.isBlank() ? null : country.trim().toUpperCase(java.util.Locale.ROOT);
        node.priority = priority;
        node.status = NodeStatus.ACTIVE;
        node.createdAt = Instant.now();
        return node;
    }

    public void deactivate() {
        this.status = NodeStatus.INACTIVE;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public NodeType getType() {
        return type;
    }

    public String getCountry() {
        return country;
    }

    public int getPriority() {
        return priority;
    }

    public NodeStatus getStatus() {
        return status;
    }
}
