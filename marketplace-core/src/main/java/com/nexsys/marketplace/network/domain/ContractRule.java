package com.nexsys.marketplace.network.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Regla de un contrato (WF-08): tipo (descuento, lista de precios, plazo, compromiso, territorio), ambito
 * ({@code SKU} > {@code PRODUCT} > {@code CATEGORY} > {@code MANUFACTURER}), valor en JSON, prioridad y si
 * se apila. {@code MANUFACTURER} aplica a todo el fabricante del contrato; los demas ambitos solo cuando
 * su {@code scopeRef} coincide con el SKU pedido (TODO(E3/WF-10): resolver producto y categoria del SKU).
 */
@Entity
@Table(name = "contract_rule")
public class ContractRule {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "contract_id", nullable = false, updatable = false)
    private UUID contractId;

    @Enumerated(EnumType.STRING)
    @Column(name = "rule_type", nullable = false, length = 16)
    private ContractRuleType ruleType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ContractRuleScope scope;

    @Column(name = "scope_ref")
    private UUID scopeRef;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "value_json", nullable = false)
    private String valueJson;

    @Column(nullable = false)
    private int priority;

    @Column(nullable = false)
    private boolean stackable;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Version
    private long version;

    protected ContractRule() {
        // Requerido por JPA.
    }

    private ContractRule(UUID id, UUID tenantId, UUID contractId, ContractRuleType ruleType, ContractRuleScope scope,
                         UUID scopeRef, String valueJson, int priority, boolean stackable) {
        this.id = Objects.requireNonNull(id, "id");
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.contractId = Objects.requireNonNull(contractId, "contractId");
        this.ruleType = Objects.requireNonNull(ruleType, "ruleType");
        this.scope = scope == null ? ContractRuleScope.MANUFACTURER : scope;
        if (this.scope == ContractRuleScope.MANUFACTURER) {
            this.scopeRef = null;
        } else {
            if (scopeRef == null) {
                throw new DomainException(ErrorCode.VALIDATION_FAILED,
                        "Una regla con ambito " + this.scope + " requiere scopeRef");
            }
            this.scopeRef = scopeRef;
        }
        if (valueJson == null || !valueJson.trim().startsWith("{") || !valueJson.trim().endsWith("}")) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "valueJson debe ser un objeto JSON");
        }
        this.valueJson = valueJson.trim();
        if (priority < 0 || priority > 1000) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La prioridad debe estar entre 0 y 1000");
        }
        this.priority = priority;
        this.stackable = stackable;
        this.createdAt = Instant.now();
    }

    public static ContractRule define(UUID id, UUID tenantId, UUID contractId, ContractRuleType ruleType,
                                      ContractRuleScope scope, UUID scopeRef, String valueJson, int priority,
                                      boolean stackable) {
        return new ContractRule(id, tenantId, contractId, ruleType, scope, scopeRef, valueJson, priority, stackable);
    }

    /** Especificidad del ambito: SKU 4, PRODUCT 3, CATEGORY 2, MANUFACTURER 1. */
    public int specificity() {
        return scope.specificity();
    }

    /** {@code true} si la regla aplica al SKU pedido. */
    public boolean appliesTo(UUID skuId) {
        if (scope == ContractRuleScope.MANUFACTURER) {
            return true;
        }
        return skuId != null && skuId.equals(scopeRef);
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getContractId() {
        return contractId;
    }

    public ContractRuleType getRuleType() {
        return ruleType;
    }

    public ContractRuleScope getScope() {
        return scope;
    }

    public UUID getScopeRef() {
        return scopeRef;
    }

    public String getValueJson() {
        return valueJson;
    }

    public int getPriority() {
        return priority;
    }

    public boolean isStackable() {
        return stackable;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
