package com.nexsys.marketplace.network.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/** Contacto de un partner (WF-07): nombre, correo, telefono y rol. Un contacto se puede dar de baja. */
@Entity
@Table(name = "partner_contact")
public class PartnerContact {

    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "partner_id", nullable = false, updatable = false)
    private UUID partnerId;

    @Column(nullable = false, length = 160)
    private String name;

    @Column(nullable = false, length = 200)
    private String email;

    @Column(length = 40)
    private String phone;

    @Column(length = 64)
    private String role;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected PartnerContact() {
        // Requerido por JPA.
    }

    private PartnerContact(UUID id, UUID tenantId, UUID partnerId, String name, String email, String phone,
                           String role) {
        this.id = Objects.requireNonNull(id, "id");
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.partnerId = Objects.requireNonNull(partnerId, "partnerId");
        if (name == null || name.isBlank() || name.trim().length() > 160) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El nombre del contacto es obligatorio");
        }
        this.name = name.trim();
        if (email == null || !EMAIL_PATTERN.matcher(email.trim()).matches() || email.trim().length() > 200) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El correo del contacto no es valido");
        }
        this.email = email.trim().toLowerCase(Locale.ROOT);
        this.phone = optional(phone, 40);
        this.role = optional(role, 64);
        this.createdAt = Instant.now();
    }

    public static PartnerContact add(UUID id, UUID tenantId, UUID partnerId, String name, String email, String phone,
                                     String role) {
        return new PartnerContact(id, tenantId, partnerId, name, email, phone, role);
    }

    private static String optional(String raw, int max) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim();
        if (value.length() > max) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El texto supera " + max + " caracteres");
        }
        return value;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getPartnerId() {
        return partnerId;
    }

    public String getName() {
        return name;
    }

    public String getEmail() {
        return email;
    }

    public String getPhone() {
        return phone;
    }

    public String getRole() {
        return role;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}

