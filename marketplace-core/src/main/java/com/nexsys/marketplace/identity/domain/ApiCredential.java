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
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Credencial de API (client credentials, WF-12). El secreto en claro solo existe en la respuesta de
 * emision o rotacion; aqui se guarda su hash ({@code secretHash}) y, durante la ventana de gracia de
 * una rotacion, el hash anterior ({@code previousSecretHash}) con su vencimiento: dos claves activas
 * en rotacion (05 §7.2). Nunca se persiste ni se devuelve el secreto en claro.
 */
@Entity
@Table(name = "api_credential")
public class ApiCredential {

    private static final int MAX_NAME = 120;
    private static final int MAX_SCOPES = 512;
    private static final Pattern CLIENT_ID_PATTERN = Pattern.compile("^mc_[a-z0-9]{8,60}$");
    private static final Pattern SCOPE_PATTERN = Pattern.compile("^[a-z][a-z0-9_.:-]{0,63}$");

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(nullable = false, length = MAX_NAME)
    private String name;

    @Column(name = "client_id", nullable = false, updatable = false, length = 64)
    private String clientId;

    @Column(name = "secret_hash", nullable = false, length = 100)
    private String secretHash;

    @Column(name = "previous_secret_hash", length = 100)
    private String previousSecretHash;

    @Column(name = "previous_secret_expires_at")
    private Instant previousSecretExpiresAt;

    @Column(nullable = false, length = MAX_SCOPES)
    private String scopes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ApiCredentialStatus status;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "last_used_at")
    private Instant lastUsedAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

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

    protected ApiCredential() {
        // Requerido por JPA.
    }

    private ApiCredential(UUID id, UUID tenantId, String name, String clientId, String secretHash,
                          String scopes, Instant expiresAt, UUID createdBy) {
        this.id = Objects.requireNonNull(id, "id");
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.name = requireName(name);
        this.clientId = requireClientId(clientId);
        this.secretHash = requireHash(secretHash);
        this.scopes = normalizeScopes(scopes);
        this.status = ApiCredentialStatus.ACTIVE;
        this.expiresAt = expiresAt;
        this.createdAt = Instant.now();
        this.createdBy = createdBy;
    }

    public static ApiCredential issue(UUID id, UUID tenantId, String name, String clientId, String secretHash,
                                      List<String> scopes, Instant expiresAt, UUID createdBy) {
        return new ApiCredential(id, tenantId, name, clientId, secretHash, joinScopes(scopes), expiresAt, createdBy);
    }

    /**
     * Rota el secreto: el hash vigente pasa a {@code previousSecretHash} hasta
     * {@code previousValidUntil} y el nuevo hash queda como vigente. Ambas claves son validas en la
     * ventana de gracia.
     */
    public void rotate(String newSecretHash, Instant previousValidUntil, UUID updatedBy) {
        if (status == ApiCredentialStatus.REVOKED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "Una credencial revocada no se puede rotar");
        }
        this.previousSecretHash = this.secretHash;
        this.previousSecretExpiresAt = Objects.requireNonNull(previousValidUntil, "previousValidUntil");
        this.secretHash = requireHash(newSecretHash);
        this.updatedBy = updatedBy;
        this.updatedAt = Instant.now();
    }

    public void revoke(Instant at, UUID updatedBy) {
        if (status == ApiCredentialStatus.REVOKED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "La credencial ya esta revocada");
        }
        this.status = ApiCredentialStatus.REVOKED;
        this.revokedAt = Objects.requireNonNull(at, "at");
        this.updatedBy = updatedBy;
        this.updatedAt = at;
    }

    /** El secreto presentado es valido si coincide con el hash vigente o con el anterior dentro de la gracia. */
    public boolean verify(SecretHasher hasher, String rawSecret, Instant now) {
        if (status != ApiCredentialStatus.ACTIVE || rawSecret == null || rawSecret.isBlank()) {
            return false;
        }
        if (expiresAt != null && !expiresAt.isAfter(now)) {
            return false;
        }
        if (hasher.matches(rawSecret, secretHash)) {
            return true;
        }
        return previousSecretHash != null
                && previousSecretExpiresAt != null
                && previousSecretExpiresAt.isAfter(now)
                && hasher.matches(rawSecret, previousSecretHash);
    }

    public List<String> getScopes() {
        if (scopes == null || scopes.isBlank()) {
            return List.of();
        }
        return Arrays.asList(scopes.split(","));
    }

    public static String joinScopes(List<String> rawScopes) {
        if (rawScopes == null || rawScopes.isEmpty()) {
            return "";
        }
        String joined = rawScopes.stream()
                .map(ApiCredential::normalizeScope)
                .distinct()
                .sorted()
                .reduce((a, b) -> a + "," + b)
                .orElse("");
        if (joined.length() > MAX_SCOPES) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La lista de scopes excede " + MAX_SCOPES + " caracteres");
        }
        return joined;
    }

    private static String normalizeScopes(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        return joinScopes(Arrays.asList(raw.split(",")));
    }

    private static String normalizeScope(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El scope es obligatorio");
        }
        String value = raw.trim().toLowerCase(Locale.ROOT);
        if (!SCOPE_PATTERN.matcher(value).matches()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Scope invalido: " + raw);
        }
        return value;
    }

    private static String requireName(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El nombre de la credencial es obligatorio");
        }
        String value = raw.trim();
        if (value.length() > MAX_NAME) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El nombre excede " + MAX_NAME + " caracteres");
        }
        return value;
    }

    private static String requireClientId(String raw) {
        if (raw == null || !CLIENT_ID_PATTERN.matcher(raw).matches()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "clientId invalido");
        }
        return raw;
    }

    private static String requireHash(String raw) {
        if (raw == null || raw.isBlank() || raw.length() > 100) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El hash del secreto es obligatorio y de maximo 100 caracteres");
        }
        return raw;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public String getName() {
        return name;
    }

    public String getClientId() {
        return clientId;
    }

    public String getSecretHash() {
        return secretHash;
    }

    public String getPreviousSecretHash() {
        return previousSecretHash;
    }

    public Instant getPreviousSecretExpiresAt() {
        return previousSecretExpiresAt;
    }

    public ApiCredentialStatus getStatus() {
        return status;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getLastUsedAt() {
        return lastUsedAt;
    }

    public Instant getRevokedAt() {
        return revokedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
