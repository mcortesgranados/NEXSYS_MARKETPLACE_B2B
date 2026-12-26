package com.nexsys.marketplace.catalog.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.text.Normalizer;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Categoria de un catalogo (WF-09, 02 §4.4) con {@code path} materializado ({@code portatiles/laptops}):
 * el path es el del padre mas el segmento normalizado del nombre, es unico por catalogo y permite leer un
 * subarbol con {@code path = X OR path LIKE 'X/%'}. Mover una categoria a si misma o a un descendiente es
 * {@code 422 CATEGORY_CYCLE}; {@link #moveTo(Category)} devuelve el path anterior para que el servicio
 * recalcule el subarbol. Una categoria {@code INACTIVE} no admite productos publicados
 * ({@link #acceptsPublishedProducts()}) ni subcategorias nuevas.
 */
@Entity
@Table(name = "category")
public class Category {

    private static final int MAX_PATH = 512;
    private static final int MAX_SEGMENT = 60;

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "catalog_id", nullable = false, updatable = false)
    private UUID catalogId;

    @Column(name = "parent_id")
    private UUID parentId;

    @Column(nullable = false, length = 160)
    private String name;

    @Column(nullable = false, length = 512)
    private String path;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private CategoryStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Version
    private long version;

    protected Category() {
        // Requerido por JPA.
    }

    private Category(UUID id, UUID tenantId, UUID catalogId, UUID parentId, String name, String path) {
        this.id = Objects.requireNonNull(id, "id");
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.catalogId = Objects.requireNonNull(catalogId, "catalogId");
        this.parentId = parentId;
        this.name = requireName(name);
        this.path = requirePath(path);
        this.status = CategoryStatus.ACTIVE;
        this.createdAt = Instant.now();
    }

    /** Alta de una categoria (raiz si {@code parent} es null) en {@code ACTIVE} (evento {@code CategoryCreated}). */
    public static Category create(UUID tenantId, UUID catalogId, Category parent, String name) {
        String segment = slug(name);
        if (parent == null) {
            return new Category(UUID.randomUUID(), tenantId, catalogId, null, name, segment);
        }
        if (!parent.getCatalogId().equals(catalogId)) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La categoria padre es de otro catalogo");
        }
        if (!parent.acceptsPublishedProducts()) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Una categoria INACTIVE no admite subcategorias nuevas");
        }
        return new Category(UUID.randomUUID(), tenantId, catalogId, parent.getId(), name,
                parent.getPath() + "/" + segment);
    }

    /**
     * Mueve la categoria bajo {@code newParent} (null = raiz) y recalcula su {@code path}. Devuelve el path
     * anterior si cambio (para que el servicio repathee el subarbol) o {@code null} si no hubo cambio.
     * Mover a si misma o a un descendiente es {@code 422 CATEGORY_CYCLE}.
     */
    public String moveTo(Category newParent) {
        String newPath;
        if (newParent == null) {
            newPath = slug(name);
        } else {
            if (!newParent.getCatalogId().equals(catalogId)) {
                throw new DomainException(ErrorCode.VALIDATION_FAILED, "La categoria destino es de otro catalogo");
            }
            boolean descendant = newParent.getId().equals(id)
                    || newParent.getPath().equals(path)
                    || newParent.getPath().startsWith(path + "/");
            if (descendant) {
                throw new DomainException(ErrorCode.CATEGORY_CYCLE,
                        "No se puede mover la categoria " + path + " a su descendiente " + newParent.getPath());
            }
            newPath = newParent.getPath() + "/" + slug(name);
        }
        if (newPath.equals(path)) {
            return null;
        }
        String previousPath = this.path;
        this.parentId = newParent == null ? null : newParent.getId();
        this.path = requirePath(newPath);
        return previousPath;
    }

    /** {@code true} si la categoria admite productos publicados (solo las ACTIVE). */
    public boolean acceptsPublishedProducts() {
        return status == CategoryStatus.ACTIVE;
    }

    public void deactivate() {
        if (status == CategoryStatus.INACTIVE) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "La categoria ya esta INACTIVE");
        }
        this.status = CategoryStatus.INACTIVE;
    }

    public void activate() {
        if (status == CategoryStatus.ACTIVE) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "La categoria ya esta ACTIVE");
        }
        this.status = CategoryStatus.ACTIVE;
    }

    /** Segmento normalizado del nombre: minusculas sin acentos, separado por guiones ({@code "Laptops Pro" -> "laptops-pro"}). */
    public static String slug(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El nombre de la categoria es obligatorio");
        }
        String decomposed = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD);
        String ascii = decomposed.replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
        String segment = ascii.replaceAll("[^a-z0-9]+", "-").replaceAll("(^-+)|(-+$)", "");
        if (segment.isEmpty()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "El nombre de la categoria no produce un segmento valido (use letras o numeros)");
        }
        if (segment.length() > MAX_SEGMENT) {
            segment = segment.substring(0, MAX_SEGMENT).replaceAll("-+$", "");
        }
        return segment;
    }

    private static String requireName(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El nombre de la categoria es obligatorio");
        }
        String value = raw.trim();
        if (value.length() > 160) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El nombre de la categoria excede 160 caracteres");
        }
        return value;
    }

    private static String requirePath(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El path de la categoria es obligatorio");
        }
        if (raw.length() > MAX_PATH) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "El path de la categoria excede " + MAX_PATH + " caracteres (jerarquia demasiado profunda)");
        }
        return raw;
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

    public UUID getParentId() {
        return parentId;
    }

    public String getName() {
        return name;
    }

    public String getPath() {
        return path;
    }

    public CategoryStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public long getVersion() {
        return version;
    }
}
