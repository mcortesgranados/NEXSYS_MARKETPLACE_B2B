package com.nexsys.marketplace.tenancy.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.time.ZoneId;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

@Entity
@Table(name = "tenant")
public class Tenant {

    private static final Pattern CODE_PATTERN = Pattern.compile("^[A-Z0-9][A-Z0-9_-]{2,31}$");

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(nullable = false, unique = true, length = 32)
    private String code;

    @Column(nullable = false, length = 160)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private TenantType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private TenantStatus status;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false, length = 64)
    private String timezone;

    @Column(nullable = false)
    private Instant createdAt;

    @Version
    private long version;

    protected Tenant() {
        // Requerido por JPA.
    }

    private Tenant(
            UUID id,
            String code,
            String name,
            TenantType type,
            String currency,
            String timezone
    ) {
        this.id = Objects.requireNonNull(id, "id");
        this.code = normalizeCode(code);
        this.name = requireName(name);
        this.type = Objects.requireNonNull(type, "type");
        this.status = TenantStatus.ACTIVE;
        this.currency = normalizeCurrency(currency);
        this.timezone = validateTimezone(timezone);
        this.createdAt = Instant.now();
    }

    public static Tenant create(
            String code,
            String name,
            TenantType type,
            String currency,
            String timezone
    ) {
        return new Tenant(UUID.randomUUID(), code, name, type, currency, timezone);
    }

    public void suspend() {
        if (status == TenantStatus.SUSPENDED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "El tenant ya esta suspendido");
        }
        if (status == TenantStatus.CLOSED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "Un tenant cerrado no puede suspenderse");
        }
        this.status = TenantStatus.SUSPENDED;
    }

    public void activate() {
        if (status == TenantStatus.ACTIVE) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "El tenant ya esta activo");
        }
        if (status == TenantStatus.CLOSED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "Un tenant cerrado no puede reactivarse");
        }
        this.status = TenantStatus.ACTIVE;
    }

    private static String normalizeCode(String raw) {
        if (raw == null) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El codigo del tenant es obligatorio");
        }
        String value = raw.trim().toUpperCase(Locale.ROOT);
        if (!CODE_PATTERN.matcher(value).matches()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "El codigo debe tener 3 a 32 caracteres: letras, numeros, guion o guion bajo"
            );
        }
        return value;
    }

    private static String requireName(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El nombre del tenant es obligatorio");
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

    private static String validateTimezone(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La zona horaria es obligatoria");
        }
        String value = raw.trim();
        try {
            ZoneId.of(value);
        } catch (RuntimeException ex) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Zona horaria invalida: " + value);
        }
        return value;
    }

    public UUID getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public TenantType getType() {
        return type;
    }

    public TenantStatus getStatus() {
        return status;
    }

    public String getCurrency() {
        return currency;
    }

    public String getTimezone() {
        return timezone;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public long getVersion() {
        return version;
    }
}
