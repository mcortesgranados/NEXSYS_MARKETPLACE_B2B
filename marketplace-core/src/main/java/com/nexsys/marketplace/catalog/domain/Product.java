package com.nexsys.marketplace.catalog.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "product")
public class Product {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "catalog_id", nullable = false, updatable = false)
    private UUID catalogId;

    @Column(nullable = false, updatable = false)
    private UUID manufacturerId;

    @Column
    private UUID categoryId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ProductType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ProductStatus status;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(columnDefinition = "text")
    private String description;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "published_at")
    private Instant publishedAt;

    /** Texto normalizado para la busqueda del catalogo (WF-11, {@code V7_2}); lo mantiene {@link #touch()}. */
    @Column(name = "search_text", nullable = false, length = 1000)
    private String searchText;

    @Version
    private long version;

    @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<Sku> skus = new ArrayList<>();

    protected Product() {
        // Requerido por JPA.
    }

    private Product(
            UUID id,
            UUID tenantId,
            UUID catalogId,
            UUID manufacturerId,
            UUID categoryId,
            ProductType type,
            String name,
            String description
    ) {
        this.id = Objects.requireNonNull(id, "id");
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.catalogId = Objects.requireNonNull(catalogId, "catalogId");
        this.manufacturerId = Objects.requireNonNull(manufacturerId, "manufacturerId");
        this.categoryId = categoryId;
        this.type = Objects.requireNonNull(type, "type");
        this.status = ProductStatus.DRAFT;
        this.name = requireName(name);
        this.description = description == null ? null : description.trim();
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
        this.searchText = buildSearchText();
    }

    public static Product create(
            UUID tenantId,
            UUID catalogId,
            UUID manufacturerId,
            UUID categoryId,
            ProductType type,
            String name,
            String description
    ) {
        return new Product(
                UUID.randomUUID(),
                tenantId,
                catalogId,
                manufacturerId,
                categoryId,
                type,
                name,
                description
        );
    }

    public void addSku(Sku sku) {
        Objects.requireNonNull(sku, "sku");
        if (status == ProductStatus.ARCHIVED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "No se pueden agregar SKU a un producto archivado");
        }
        boolean duplicated = skus.stream()
                .anyMatch(existing -> existing.getSkuCode().equals(sku.getSkuCode()));
        if (duplicated) {
            throw new DomainException(ErrorCode.CONFLICT, "El SKU ya existe en este producto");
        }
        // Un producto CLOUD (suscripcion) exige plazo en todos sus SKU aunque la licencia no lo diga.
        if (type == ProductType.CLOUD && sku.getTermMonths() == null) {
            throw new DomainException(ErrorCode.SUBSCRIPTION_TERM_REQUIRED,
                    "Un SKU de producto CLOUD exige termMonths");
        }
        sku.attachTo(this);
        skus.add(sku);
        touch();
    }

    /** SKU del producto por id; si no cuelga de este producto es {@code 404 NOT_FOUND}. */
    public Sku requireSku(UUID skuId) {
        return skus.stream()
                .filter(sku -> sku.getId().equals(skuId))
                .findFirst()
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "SKU no encontrado en el producto"));
    }

    public void activateSku(UUID skuId) {
        requireSku(skuId).activate();
        touch();
    }

    /**
     * Archiva un SKU. Si el producto esta {@code PUBLISHED} y este era su ultimo SKU {@code ACTIVE}, la
     * operacion es {@code 409 ILLEGAL_STATE_TRANSITION}: un producto publicado no puede quedar sin SKU activo.
     */
    public void archiveSku(UUID skuId) {
        Sku sku = requireSku(skuId);
        if (status == ProductStatus.PUBLISHED && sku.getStatus() == SkuStatus.ACTIVE) {
            long active = skus.stream().filter(other -> other.getStatus() == SkuStatus.ACTIVE).count();
            if (active <= 1) {
                throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                        "Un producto publicado no puede quedar sin SKU activo");
            }
        }
        sku.archive();
        touch();
    }

    public void updateSku(UUID skuId, String name, String uom, String taxCategory, LicenseType licenseType,
                          Integer termMonths, String attributes) {
        Sku sku = requireSku(skuId);
        Integer effectiveTerm = termMonths;
        if (type == ProductType.CLOUD && effectiveTerm == null) {
            throw new DomainException(ErrorCode.SUBSCRIPTION_TERM_REQUIRED,
                    "Un SKU de producto CLOUD exige termMonths");
        }
        sku.update(name, uom, taxCategory, licenseType, effectiveTerm, attributes);
        touch();
    }

    public void publish() {
        if (status == ProductStatus.PUBLISHED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "El producto ya esta publicado");
        }
        if (status == ProductStatus.ARCHIVED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "Un producto archivado no puede publicarse");
        }
        boolean hasActiveSku = skus.stream().anyMatch(sku -> sku.getStatus() == SkuStatus.ACTIVE);
        if (!hasActiveSku) {
            throw new DomainException(ErrorCode.PRODUCT_WITHOUT_ACTIVE_SKU,
                    "Un producto debe tener al menos un SKU activo para publicarse");
        }
        this.status = ProductStatus.PUBLISHED;
        this.publishedAt = Instant.now();
        touch();
    }

    /** Actualiza {@code updatedAt} y recalcula el texto de busqueda; lo llaman todas las mutaciones. */
    private void touch() {
        this.updatedAt = Instant.now();
        this.searchText = buildSearchText();
    }

    /**
     * Texto normalizado de busqueda (WF-11): nombre del producto mas el nombre y los atributos JSON de sus
     * SKU no archivados, normalizados con {@link SearchText} (minusculas, sin acentos, {@code [a-z0-9] y
     * espacios, recortado a 1000).
     */
    private String buildSearchText() {
        List<String> parts = new ArrayList<>();
        for (Sku sku : skus) {
            if (sku.getStatus() == SkuStatus.ARCHIVED) {
                continue;
            }
            parts.add(sku.getName());
            if (sku.getAttributes() != null) {
                parts.add(sku.getAttributes());
            }
        }
        return SearchText.compose(name, parts);
    }

    public void archive() {
        if (status == ProductStatus.ARCHIVED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "El producto ya esta archivado");
        }
        this.status = ProductStatus.ARCHIVED;
        touch();
    }

    private static String requireName(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El nombre del producto es obligatorio");
        }
        String value = raw.trim();
        if (value.length() > 200) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El nombre excede 200 caracteres");
        }
        return value;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getCatalogId() {
        return catalogId;
    }

    public UUID getManufacturerId() {
        return manufacturerId;
    }

    public UUID getCategoryId() {
        return categoryId;
    }

    public ProductType getType() {
        return type;
    }

    public ProductStatus getStatus() {
        return status;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }

    public String getSearchText() {
        return searchText;
    }

    public long getVersion() {
        return version;
    }

    public List<Sku> getSkus() {
        return Collections.unmodifiableList(skus);
    }
}
