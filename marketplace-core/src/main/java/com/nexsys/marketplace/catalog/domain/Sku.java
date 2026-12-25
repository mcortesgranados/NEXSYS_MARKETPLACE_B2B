package com.nexsys.marketplace.catalog.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

@Entity
@Table(name = "sku")
public class Sku {

    private static final Pattern SKU_CODE_PATTERN = Pattern.compile("^[A-Z0-9][A-Z0-9._-]{2,63}$");

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    /** Desnormalizado desde el producto en V3 (WF-04): sin esta columna RLS no puede aplicarse al SKU. */
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(nullable = false, unique = true, length = 64)
    private String skuCode;

    @Column(nullable = false, length = 200)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private SkuStatus status;

    @Column
    private Integer termMonths;

    @Column(nullable = false)
    private Instant createdAt;

    @Version
    private long version;

    protected Sku() {
        // Requerido por JPA.
    }

    private Sku(UUID id, String skuCode, String name, Integer termMonths) {
        this.id = Objects.requireNonNull(id, "id");
        this.skuCode = normalizeSkuCode(skuCode);
        this.name = requireName(name);
        this.status = SkuStatus.ACTIVE;
        this.termMonths = validateTermMonths(termMonths);
        this.createdAt = Instant.now();
    }

    public static Sku create(String skuCode, String name, Integer termMonths) {
        return new Sku(UUID.randomUUID(), skuCode, name, termMonths);
    }

    void attachTo(Product product) {
        if (this.product != null && !this.product.getId().equals(product.getId())) {
            throw new DomainException(ErrorCode.CONFLICT, "El SKU ya pertenece a otro producto");
        }
        this.product = product;
        this.tenantId = product.getTenantId();
    }

    public void deactivate() {
        if (status == SkuStatus.ARCHIVED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "Un SKU archivado no puede desactivarse");
        }
        this.status = SkuStatus.INACTIVE;
    }

    private static String normalizeSkuCode(String raw) {
        if (raw == null) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El codigo del SKU es obligatorio");
        }
        String value = raw.trim().toUpperCase(Locale.ROOT);
        if (!SKU_CODE_PATTERN.matcher(value).matches()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "El SKU debe tener 3 a 64 caracteres: letras, numeros, punto, guion o guion bajo"
            );
        }
        return value;
    }

    private static String requireName(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El nombre del SKU es obligatorio");
        }
        String value = raw.trim();
        if (value.length() > 200) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El nombre del SKU excede 200 caracteres");
        }
        return value;
    }

    private static Integer validateTermMonths(Integer termMonths) {
        if (termMonths != null && termMonths <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El termino en meses debe ser positivo");
        }
        return termMonths;
    }

    public UUID getId() {
        return id;
    }

    public Product getProduct() {
        return product;
    }

    public String getSkuCode() {
        return skuCode;
    }

    public String getName() {
        return name;
    }

    public SkuStatus getStatus() {
        return status;
    }

    public Integer getTermMonths() {
        return termMonths;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public long getVersion() {
        return version;
    }
}
