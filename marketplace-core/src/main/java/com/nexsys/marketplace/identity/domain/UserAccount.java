package com.nexsys.marketplace.identity.domain;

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
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Cuenta de usuario de un tenant (WF-12). No guarda contrasena: la identidad la prueba el IdP y se
 * vincula por {@code idpSubject} (claim {@code sub}). {@code tokenVersion} es el mecanismo de
 * revocacion: el JWT lleva {@code tv} y el filtro de tenant lo compara contra este valor en cada
 * peticion (05 §7.2).
 */
@Entity
@Table(name = "user_account")
public class UserAccount {

    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final int MAX_EMAIL = 320;
    private static final int MAX_NAME = 160;
    private static final int MAX_SUBJECT = 200;

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(nullable = false, length = MAX_EMAIL)
    private String email;

    @Column(name = "display_name", nullable = false, length = MAX_NAME)
    private String displayName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private UserStatus status;

    @Column(name = "idp_subject", length = MAX_SUBJECT)
    private String idpSubject;

    @Column(name = "token_version", nullable = false)
    private int tokenVersion;

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "updated_by")
    private UUID updatedBy;

    @Version
    private long version;

    protected UserAccount() {
        // Requerido por JPA.
    }

    private UserAccount(UUID id, UUID tenantId, String email, String displayName, UUID createdBy) {
        this.id = Objects.requireNonNull(id, "id");
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.email = normalizeEmail(email);
        this.displayName = normalizeDisplayName(displayName);
        this.status = UserStatus.INVITED;
        this.tokenVersion = 1;
        this.createdAt = Instant.now();
        this.createdBy = createdBy;
    }

    public static UserAccount invite(UUID id, UUID tenantId, String email, String displayName, UUID createdBy) {
        return new UserAccount(id, tenantId, email, displayName, createdBy);
    }

    /** Vincula el sujeto del IdP (claim {@code sub}); la primera vinculacion activa la cuenta. */
    public void bindIdpSubject(String subject) {
        if (status == UserStatus.SUSPENDED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "Un usuario suspendido no puede vincularse a una identidad");
        }
        String normalized = normalizeSubject(subject);
        if (idpSubject != null && !idpSubject.equals(normalized)) {
            throw new DomainException(ErrorCode.CONFLICT, "El usuario ya esta vinculado a otra identidad");
        }
        this.idpSubject = normalized;
        if (status == UserStatus.INVITED) {
            this.status = UserStatus.ACTIVE;
        }
        this.updatedAt = Instant.now();
    }

    public void suspend(UUID updatedBy) {
        if (status == UserStatus.SUSPENDED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "El usuario ya esta suspendido");
        }
        this.status = UserStatus.SUSPENDED;
        this.updatedBy = updatedBy;
        this.updatedAt = Instant.now();
    }

    public void reactivate(UUID updatedBy) {
        if (status == UserStatus.ACTIVE) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "El usuario ya esta activo");
        }
        if (idpSubject == null) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "Un usuario sin identidad vinculada no puede reactivarse");
        }
        this.status = UserStatus.ACTIVE;
        this.updatedBy = updatedBy;
        this.updatedAt = Instant.now();
    }

    /** Invalida todos los tokens ya emitidos para el usuario (05 §7.2). Devuelve la nueva version. */
    public int revokeSessions(UUID updatedBy) {
        this.tokenVersion += 1;
        this.updatedBy = updatedBy;
        this.updatedAt = Instant.now();
        return this.tokenVersion;
    }

    public void markLogin(Instant at, UUID updatedBy) {
        if (status != UserStatus.ACTIVE) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "Solo un usuario activo puede iniciar sesion");
        }
        this.lastLoginAt = Objects.requireNonNull(at, "at");
        this.updatedBy = updatedBy;
        this.updatedAt = at;
    }

    private static String normalizeEmail(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El correo del usuario es obligatorio");
        }
        String value = raw.trim().toLowerCase(Locale.ROOT);
        if (value.length() > MAX_EMAIL || !EMAIL_PATTERN.matcher(value).matches()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Correo de usuario invalido");
        }
        return value;
    }

    private static String normalizeDisplayName(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El nombre del usuario es obligatorio");
        }
        String value = raw.trim();
        if (value.length() > MAX_NAME) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El nombre excede " + MAX_NAME + " caracteres");
        }
        return value;
    }

    private static String normalizeSubject(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El sujeto del IdP es obligatorio");
        }
        String value = raw.trim();
        if (value.length() > MAX_SUBJECT) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El sujeto del IdP excede " + MAX_SUBJECT + " caracteres");
        }
        return value;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public String getEmail() {
        return email;
    }

    public String getDisplayName() {
        return displayName;
    }

    public UserStatus getStatus() {
        return status;
    }

    public String getIdpSubject() {
        return idpSubject;
    }

    public int getTokenVersion() {
        return tokenVersion;
    }

    public Instant getLastLoginAt() {
        return lastLoginAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public long getVersion() {
        return version;
    }
}
