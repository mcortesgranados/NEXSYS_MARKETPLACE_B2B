package com.nexsys.marketplace.audit.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Calculo de la cadena de hash de la auditoria (WF-14, 05 §7.3).
 *
 * <pre>
 * hash = SHA-256( previous_hash ‖ tenant_id ‖ occurred_at ‖ actor_id ‖ action ‖ resource_type
 *                 ‖ resource_id ‖ before_hash ‖ after_hash ‖ correlation_id )
 * </pre>
 *
 * <p>Codificacion canonica: los campos se unen con {@code |} y un valor nulo se escribe vacio; la cadena
 * empieza por {@code v1} para poder versionar la formula. {@code occurred_at} se trunca a microsegundos
 * (precision de {@code timestamptz}) y se escribe en ISO-8601 UTC, de modo que el recalculo al releer el
 * evento produce exactamente el mismo texto. {@code before_hash}/{@code after_hash} son el SHA-256 del
 * JSON de {@code before_json}/{@code after_json} tal como se guardo.</p>
 */
public final class AuditHash {

    /** Version de la formula de encadenado. */
    public static final String VERSION = "v1";
    private static final char SEPARATOR = '|';

    private AuditHash() {
    }

    public static String chain(String previousHash, UUID tenantId, Instant occurredAt, UUID actorId,
                               String action, String resourceType, UUID resourceId,
                               String beforeHash, String afterHash, String correlationId) {
        StringBuilder payload = new StringBuilder(320);
        payload.append(VERSION);
        append(payload, previousHash);
        append(payload, tenantId == null ? null : tenantId.toString());
        append(payload, occurredAt == null ? null : occurredAt.truncatedTo(ChronoUnit.MICROS).toString());
        append(payload, actorId == null ? null : actorId.toString());
        append(payload, action);
        append(payload, resourceType);
        append(payload, resourceId == null ? null : resourceId.toString());
        append(payload, beforeHash);
        append(payload, afterHash);
        append(payload, correlationId);
        return sha256Hex(payload.toString());
    }

    /** SHA-256 en hexadecimal minuscula de un texto UTF-8. */
    public static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 no disponible en la JVM", impossible);
        }
    }

    private static void append(StringBuilder payload, String value) {
        payload.append(SEPARATOR);
        if (value != null) {
            payload.append(value);
        }
    }
}
