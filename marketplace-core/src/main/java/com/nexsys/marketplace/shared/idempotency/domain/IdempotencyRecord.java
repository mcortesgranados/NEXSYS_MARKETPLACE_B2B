package com.nexsys.marketplace.shared.idempotency.domain;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Objects;

/**
 * Registro de idempotencia HTTP: la clave (tenant_id, key) identifica un intento; el hash del request
 * distingue el reintento legitimo de la reutilizacion indebida de la clave.
 */
@Entity
@Table(name = "idempotency_record")
public class IdempotencyRecord {

    @EmbeddedId
    private IdempotencyKey id;

    @Column(nullable = false, length = 160)
    private String operation;

    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private IdempotencyStatus status;

    @Column(name = "response_status")
    private Integer responseStatus;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "response_body")
    private String responseBody;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    protected IdempotencyRecord() {
    }

    private IdempotencyRecord(IdempotencyKey id, String operation, String requestHash,
                              Instant createdAt, Instant expiresAt) {
        this.id = Objects.requireNonNull(id, "id");
        this.operation = Objects.requireNonNull(operation, "operation");
        this.requestHash = Objects.requireNonNull(requestHash, "requestHash");
        this.status = IdempotencyStatus.IN_PROGRESS;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
    }

    public static IdempotencyRecord inProgress(IdempotencyKey id, String operation, String requestHash,
                                               Instant createdAt, Instant expiresAt) {
        return new IdempotencyRecord(id, operation, requestHash, createdAt, expiresAt);
    }

    public void complete(int responseStatus, String responseBody) {
        this.responseStatus = responseStatus;
        this.responseBody = responseBody;
        this.status = IdempotencyStatus.COMPLETED;
    }

    /**
     * Reinicia un registro caducado (TTL vencido): la clave se trata como nueva, con la operacion y la
     * huella de la solicitud actual. Se prefiere reiniciar sobre borrar e insertar para no chocar con la
     * PK en la misma transaccion; la purga diaria borra despues los caducados.
     */
    public void restart(String operation, String requestHash, Instant createdAt, Instant expiresAt) {
        this.operation = Objects.requireNonNull(operation, "operation");
        this.requestHash = Objects.requireNonNull(requestHash, "requestHash");
        this.status = IdempotencyStatus.IN_PROGRESS;
        this.responseStatus = null;
        this.responseBody = null;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
    }

    public IdempotencyKey getId() {
        return id;
    }

    public String getOperation() {
        return operation;
    }

    public String getRequestHash() {
        return requestHash;
    }

    public IdempotencyStatus getStatus() {
        return status;
    }

    public Integer getResponseStatus() {
        return responseStatus;
    }

    public String getResponseBody() {
        return responseBody;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }
}
