package com.nexsys.marketplace.audit.domain;

import java.time.Instant;

/**
 * Resultado de verificar la cadena de auditoria de un tenant (WF-14).
 *
 * @param valid           {@code true} si toda la cadena y la cabeza coinciden
 * @param events          eventos encadenados revisados
 * @param lastSequence    ultima secuencia revisada ({@code 0} si no hay eventos)
 * @param headSequence    {@code audit_chain_head.last_sequence} observada
 * @param brokenSequence  secuencia del primer evento que rompe la cadena, o {@code null} si es valida
 * @param reason          {@code OK}, {@code SEQUENCE_GAP}, {@code LINK_MISMATCH}, {@code HASH_MISMATCH} o
 *                        {@code HEAD_MISMATCH}
 * @param verifiedAt      instante de la verificacion
 */
public record AuditVerification(boolean valid, long events, long lastSequence, long headSequence,
                                Long brokenSequence, String reason, Instant verifiedAt) {

    public static final String OK = "OK";
    public static final String SEQUENCE_GAP = "SEQUENCE_GAP";
    public static final String LINK_MISMATCH = "LINK_MISMATCH";
    public static final String HASH_MISMATCH = "HASH_MISMATCH";
    public static final String HEAD_MISMATCH = "HEAD_MISMATCH";

    public static AuditVerification valid(long events, long lastSequence, long headSequence, Instant at) {
        return new AuditVerification(true, events, lastSequence, headSequence, null, OK, at);
    }

    public static AuditVerification broken(long events, long lastSequence, long headSequence, Long brokenSequence,
                                           String reason, Instant at) {
        return new AuditVerification(false, events, lastSequence, headSequence, brokenSequence, reason, at);
    }
}
