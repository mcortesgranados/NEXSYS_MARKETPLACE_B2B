package com.nexsys.marketplace.network.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/** Programa de un fabricante (WF-05, 02 §4.2): agrupa partners por nivel (tier) con vigencia. */
@Entity
@Table(name = "manufacturer_program")
public class ManufacturerProgram {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "manufacturer_id", nullable = false, updatable = false)
    private UUID manufacturerId;

    @Column(nullable = false, length = 32)
    private String code;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false, length = 32)
    private String tier;

    @Column(name = "valid_from", nullable = false)
    private LocalDate validFrom;

    @Column(name = "valid_to")
    private LocalDate validTo;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ManufacturerProgram() {
        // Requerido por JPA.
    }

    private ManufacturerProgram(UUID id, UUID manufacturerId, String code, String name, String tier,
                                LocalDate validFrom, LocalDate validTo) {
        this.id = Objects.requireNonNull(id, "id");
        this.manufacturerId = Objects.requireNonNull(manufacturerId, "manufacturerId");
        this.code = requireText(code, 32, "El codigo del programa es obligatorio").toUpperCase(Locale.ROOT);
        this.name = requireText(name, 120, "El nombre del programa es obligatorio");
        this.tier = requireText(tier, 32, "El nivel del programa es obligatorio").toUpperCase(Locale.ROOT);
        if (validFrom == null) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El programa requiere validFrom");
        }
        this.validFrom = validFrom;
        if (validTo != null && !validTo.isAfter(validFrom)) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "validTo debe ser posterior a validFrom");
        }
        this.validTo = validTo;
        this.createdAt = Instant.now();
    }

    public static ManufacturerProgram create(UUID id, UUID manufacturerId, String code, String name, String tier,
                                             LocalDate validFrom, LocalDate validTo) {
        return new ManufacturerProgram(id, manufacturerId, code, name, tier, validFrom, validTo);
    }

    public boolean isEffectiveAt(LocalDate onDate) {
        return !onDate.isBefore(validFrom) && (validTo == null || !onDate.isAfter(validTo));
    }

    private static String requireText(String raw, int max, String message) {
        if (raw == null || raw.isBlank() || raw.trim().length() > max) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, message);
        }
        return raw.trim();
    }

    public UUID getId() {
        return id;
    }

    public UUID getManufacturerId() {
        return manufacturerId;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getTier() {
        return tier;
    }

    public LocalDate getValidFrom() {
        return validFrom;
    }

    public LocalDate getValidTo() {
        return validTo;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
