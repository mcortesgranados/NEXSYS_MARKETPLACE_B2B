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
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * SKU de un producto (WF-10, 02 §4.4). Pertenece a un unico {@link Product} (y por tanto a su fabricante
 * y su tenant), tiene {@code uom}, categoria fiscal, tipo de licencia, plazo en meses (obligatorio en
 * {@code SUBSCRIPTION}/{@code TRIAL} y en productos {@code CLOUD}) y un mapa JSON {@code attributes} con los
 * valores de atributo del catalogo (los normalizados para busqueda viven en {@code sku_attribute_value}).
 * {@code skuCode} es unico por tenant y {@code version} detecta ediciones concurrentes.
 */
@Entity
@Table(name = "sku", uniqueConstraints = @UniqueConstraint(name = "uk_sku_tenant_code",
        columnNames = {"tenant_id", "sku_code"}))
public class Sku {

    private static final Pattern SKU_CODE_PATTERN = Pattern.compile("^[A-Z0-9][A-Z0-9._-]{2,63}$");
    private static final Pattern UOM_PATTERN = Pattern.compile("^[A-Z0-9_]{1,16}$");
    private static final Pattern TAX_CATEGORY_PATTERN = Pattern.compile("^[A-Z0-9_]{1,32}$");
    private static final int MAX_ATTRIBUTES_JSON = 4000;

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false, updatable = false)
    private Product product;

    /** Desnormalizado desde el producto en V3 (WF-04): sin esta columna RLS no puede aplicarse al SKU. */
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(nullable = false, length = 64)
    private String skuCode;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(nullable = false, length = 16)
    private String uom;

    @Column(name = "tax_category", length = 32)
    private String taxCategory;

    @Enumerated(EnumType.STRING)
    @Column(name = "license_type", length = 16)
    private LicenseType licenseType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private SkuStatus status;

    @Column(name = "term_months")
    private Integer termMonths;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "attributes")
    private String attributes;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Version
    private long version;

    protected Sku() {
        // Requerido por JPA.
    }

    private Sku(UUID id, String skuCode, String name, String uom, String taxCategory, LicenseType licenseType,
                Integer termMonths, String attributes) {
        this.id = Objects.requireNonNull(id, "id");
        this.skuCode = normalizeSkuCode(skuCode);
        this.name = requireName(name);
        this.uom = normalizeUom(uom);
        this.taxCategory = normalizeTaxCategory(taxCategory);
        this.licenseType = licenseType;
        this.termMonths = validateTermMonths(termMonths);
        requireTermForLicense(licenseType, this.termMonths);
        this.attributes = normalizeAttributes(attributes);
        this.status = SkuStatus.ACTIVE;
        this.createdAt = Instant.now();
    }

    /** Alta minima (compatibilidad): unidad {@code UNIT}, sin licencia ni atributos. */
    public static Sku create(String skuCode, String name, Integer termMonths) {
        return new Sku(UUID.randomUUID(), skuCode, name, null, null, null, termMonths, null);
    }

    public static Sku create(String skuCode, String name, String uom, String taxCategory, LicenseType licenseType,
                             Integer termMonths, String attributes) {
        return new Sku(UUID.randomUUID(), skuCode, name, uom, taxCategory, licenseType, termMonths, attributes);
    }

    /** Una suscripcion o una prueba exigen plazo en meses; el resto de licencias no lo necesitan. */
    public static void requireTermForLicense(LicenseType licenseType, Integer termMonths) {
        if ((licenseType == LicenseType.SUBSCRIPTION || licenseType == LicenseType.TRIAL) && termMonths == null) {
            throw new DomainException(ErrorCode.SUBSCRIPTION_TERM_REQUIRED,
                    "Un SKU " + licenseType + " exige termMonths");
        }
    }

    /** Edicion de los datos del SKU (nombre, unidad, categoria fiscal, licencia, plazo y atributos). */
    public void update(String name, String uom, String taxCategory, LicenseType licenseType, Integer termMonths,
                       String attributes) {
        String newName = requireName(name);
        String newUom = normalizeUom(uom);
        String newTax = normalizeTaxCategory(taxCategory);
        Integer newTerm = validateTermMonths(termMonths);
        requireTermForLicense(licenseType, newTerm);
        String newAttributes = normalizeAttributes(attributes);
        this.name = newName;
        this.uom = newUom;
        this.taxCategory = newTax;
        this.licenseType = licenseType;
        this.termMonths = newTerm;
        this.attributes = newAttributes;
    }

    void attachTo(Product product) {
        if (this.product != null && !this.product.getId().equals(product.getId())) {
            throw new DomainException(ErrorCode.CONFLICT, "El SKU ya pertenece a otro producto");
        }
        this.product = product;
        this.tenantId = product.getTenantId();
    }

    /** Activa un SKU {@code INACTIVE}; uno {@code ARCHIVED} no vuelve y uno ya activo es {@code 409}. */
    public void activate() {
        if (status == SkuStatus.ARCHIVED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "Un SKU archivado no puede activarse");
        }
        if (status == SkuStatus.ACTIVE) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "El SKU ya esta activo");
        }
        this.status = SkuStatus.ACTIVE;
    }

    public void deactivate() {
        if (status == SkuStatus.ARCHIVED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "Un SKU archivado no puede desactivarse");
        }
        this.status = SkuStatus.INACTIVE;
    }

    public void archive() {
        if (status == SkuStatus.ARCHIVED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "El SKU ya esta archivado");
        }
        this.status = SkuStatus.ARCHIVED;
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

    private static String normalizeUom(String raw) {
        if (raw == null || raw.isBlank()) {
            return "UNIT";
        }
        String value = raw.trim().toUpperCase(Locale.ROOT);
        if (!UOM_PATTERN.matcher(value).matches()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "La unidad (uom) debe tener 1 a 16 caracteres: letras, numeros o guion bajo");
        }
        return value;
    }

    private static String normalizeTaxCategory(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim().toUpperCase(Locale.ROOT);
        if (!TAX_CATEGORY_PATTERN.matcher(value).matches()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "La categoria fiscal debe tener 1 a 32 caracteres: letras, numeros o guion bajo");
        }
        return value;
    }

    private static Integer validateTermMonths(Integer termMonths) {
        if (termMonths != null && termMonths <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El termino en meses debe ser positivo");
        }
        if (termMonths != null && termMonths > 600) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El termino en meses no puede exceder 600");
        }
        return termMonths;
    }

    private static String normalizeAttributes(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim();
        if (!value.startsWith("{") || !value.endsWith("}")) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "attributes debe ser un objeto JSON");
        }
        if (value.length() > MAX_ATTRIBUTES_JSON) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "attributes excede " + MAX_ATTRIBUTES_JSON + " caracteres");
        }
        return value;
    }

    public UUID getId() {
        return id;
    }

    public Product getProduct() {
        return product;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public String getSkuCode() {
        return skuCode;
    }

    public String getName() {
        return name;
    }

    public String getUom() {
        return uom;
    }

    public String getTaxCategory() {
        return taxCategory;
    }

    public LicenseType getLicenseType() {
        return licenseType;
    }

    public SkuStatus getStatus() {
        return status;
    }

    public Integer getTermMonths() {
        return termMonths;
    }

    public String getAttributes() {
        return attributes;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public long getVersion() {
        return version;
    }
}
