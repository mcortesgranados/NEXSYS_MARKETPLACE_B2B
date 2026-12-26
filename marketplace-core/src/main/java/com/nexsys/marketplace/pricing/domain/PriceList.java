package com.nexsys.marketplace.pricing.domain;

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

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "price_list")
public class PriceList {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID tenantId;

    @Column(nullable = false, updatable = false)
    private UUID manufacturerId;

    @Column(nullable = false, length = 160)
    private String name;

    /** Lista de contrato (WF-15): contrato del partner y fabricante al que pertenece, o nulo. */
    @Column(name = "contract_id", updatable = false)
    private UUID contractId;

    /** Lista por tier de partner (WF-15), o nulo. */
    @Column(name = "partner_tier", length = 32)
    private String partnerTier;

    /** Lista publica (WF-15): ultimo escalon de la resolucion. */
    @Column(name = "is_public", nullable = false)
    private boolean isPublic;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false)
    private LocalDate validFrom;

    @Column
    private LocalDate validTo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private PriceListStatus status;

    /** Version de negocio de la lista publicada (WF-16): la primera es 1; revisar crea un DRAFT con revision + 1. */
    @Column(nullable = false)
    private int revision = 1;

    @Version
    private long version;

    @OneToMany(mappedBy = "priceList", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<PriceListItem> items = new ArrayList<>();

    protected PriceList() {
        // Requerido por JPA.
    }

    private PriceList(
            UUID id,
            UUID tenantId,
            UUID manufacturerId,
            String name,
            String currency,
            LocalDate validFrom,
            LocalDate validTo
    ) {
        this.id = Objects.requireNonNull(id, "id");
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.manufacturerId = Objects.requireNonNull(manufacturerId, "manufacturerId");
        this.name = requireName(name);
        this.currency = normalizeCurrency(currency);
        this.validFrom = Objects.requireNonNull(validFrom, "validFrom");
        this.validTo = validateValidity(validFrom, validTo);
        this.status = PriceListStatus.DRAFT;
    }

    public static PriceList create(
            UUID tenantId,
            UUID manufacturerId,
            String name,
            String currency,
            LocalDate validFrom,
            LocalDate validTo
    ) {
        return new PriceList(
                UUID.randomUUID(),
                tenantId,
                manufacturerId,
                name,
                currency,
                validFrom,
                validTo
        );
    }

    /**
     * Copia DRAFT para una nueva revision (WF-16): misma identidad de negocio (fabricante, nombre, moneda,
     * vigencia, contrato, tier y publica), {@code revision + 1} y los mismos items. Solo desde ACTIVE.
     */
    public PriceList revisedCopy() {
        if (status != PriceListStatus.ACTIVE) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "Solo se revisa una lista ACTIVE");
        }
        PriceList copy = new PriceList(UUID.randomUUID(), tenantId, manufacturerId, name, currency, validFrom, validTo);
        copy.contractId = contractId;
        copy.partnerTier = partnerTier;
        copy.isPublic = isPublic;
        copy.revision = revision + 1;
        for (PriceListItem item : items) {
            copy.addItem(PriceListItem.create(item.getSkuId(), item.getListPrice(), item.getMinimumQuantity(),
                    item.getTermMonths(), item.getPriceBasis(), item.getPriority()));
        }
        return copy;
    }

    /** Falla si la lista no esta en DRAFT: una lista publicada no se edita, se revisa (WF-16). */
    public void ensureEditable() {
        if (status != PriceListStatus.DRAFT) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Una lista publicada o inactiva no se edita: cree una version nueva");
        }
    }

    public void addItem(PriceListItem item) {
        Objects.requireNonNull(item, "item");
        ensureEditable();
        boolean duplicated = items.stream().anyMatch(existing ->
                existing.getSkuId().equals(item.getSkuId())
                        && existing.getMinimumQuantity() == item.getMinimumQuantity()
                        && Objects.equals(existing.getTermMonths(), item.getTermMonths())
        );
        if (duplicated) {
            throw new DomainException(ErrorCode.CONFLICT,
                    "Ya existe un precio para el SKU con la misma cantidad minima y termino"
            );
        }
        item.attachTo(this);
        items.add(item);
    }

    public void assignContract(UUID contractId) {
        this.contractId = contractId;
    }

    public void assignPartnerTier(String tier) {
        if (tier == null || tier.isBlank()) {
            this.partnerTier = null;
            return;
        }
        String value = tier.trim().toUpperCase(Locale.ROOT);
        if (value.length() > 32) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El tier excede 32 caracteres");
        }
        this.partnerTier = value;
    }

    public void makePublic() {
        this.isPublic = true;
    }

    public void activate() {
        if (status == PriceListStatus.ACTIVE) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "La lista de precios ya esta activa");
        }
        if (status == PriceListStatus.INACTIVE) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "Una lista inactiva no puede reactivarse");
        }
        if (items.isEmpty()) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "Una lista de precios no puede activarse sin items");
        }
        this.status = PriceListStatus.ACTIVE;
    }

    public void deactivate() {
        if (status == PriceListStatus.INACTIVE) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "La lista ya esta inactiva");
        }
        this.status = PriceListStatus.INACTIVE;
    }

    private static String requireName(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El nombre de la lista es obligatorio");
        }
        String value = raw.trim();
        if (value.length() > 160) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El nombre excede 160 caracteres");
        }
        return value;
    }

    private static String normalizeCurrency(String raw) {
        if (raw == null) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La moneda es obligatoria");
        }
        String value = raw.trim().toUpperCase(Locale.ROOT);
        if (!value.matches("^[A-Z]{3}$")) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La moneda debe tener 3 letras ISO 4217");
        }
        return value;
    }

    private static LocalDate validateValidity(LocalDate validFrom, LocalDate validTo) {
        if (validTo != null && validTo.isBefore(validFrom)) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La vigencia final no puede ser anterior al inicio");
        }
        return validTo;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getManufacturerId() {
        return manufacturerId;
    }

    public String getName() {
        return name;
    }

    public String getCurrency() {
        return currency;
    }

    public LocalDate getValidFrom() {
        return validFrom;
    }

    public LocalDate getValidTo() {
        return validTo;
    }

    public UUID getContractId() {
        return contractId;
    }

    public String getPartnerTier() {
        return partnerTier;
    }

    public boolean isPublic() {
        return isPublic;
    }

    public int getRevision() {
        return revision;
    }


    public PriceListStatus getStatus() {
        return status;
    }

    public long getVersion() {
        return version;
    }

    public List<PriceListItem> getItems() {
        return Collections.unmodifiableList(items);
    }
}
