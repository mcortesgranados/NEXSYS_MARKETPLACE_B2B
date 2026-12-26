package com.nexsys.marketplace.catalog.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/** Documento de un producto (WF-10): ficha tecnica, manual, politica o certificado con su URL y vigencia. */
@Entity
@Table(name = "product_document")
public class ProductDocument {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "product_id", nullable = false, updatable = false)
    private UUID productId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ProductDocumentType type;

    @Column(nullable = false, length = 500)
    private String url;

    @Column(length = 32)
    private String version;

    @Column(name = "valid_from")
    private LocalDate validFrom;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ProductDocument() {
        // Requerido por JPA.
    }

    private ProductDocument(UUID id, UUID tenantId, UUID productId, ProductDocumentType type, String url,
                            String version, LocalDate validFrom) {
        this.id = Objects.requireNonNull(id, "id");
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.productId = Objects.requireNonNull(productId, "productId");
        this.type = Objects.requireNonNull(type, "type");
        this.url = requireUrl(url);
        this.version = normalizeVersion(version);
        this.validFrom = validFrom;
        this.createdAt = Instant.now();
    }

    public static ProductDocument create(UUID tenantId, UUID productId, ProductDocumentType type, String url,
                                         String version, LocalDate validFrom) {
        return new ProductDocument(UUID.randomUUID(), tenantId, productId, type, url, version, validFrom);
    }

    private static String requireUrl(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La URL del documento es obligatoria");
        }
        String value = raw.trim();
        if (value.length() > 500) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La URL del documento excede 500 caracteres");
        }
        if (!value.matches("^https?://\\S+$")) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La URL del documento debe empezar por http:// o https://");
        }
        return value;
    }

    private static String normalizeVersion(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim();
        if (value.length() > 32) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La version del documento excede 32 caracteres");
        }
        return value;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getProductId() {
        return productId;
    }

    public ProductDocumentType getType() {
        return type;
    }

    public String getUrl() {
        return url;
    }

    public String getVersion() {
        return version;
    }

    public LocalDate getValidFrom() {
        return validFrom;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
