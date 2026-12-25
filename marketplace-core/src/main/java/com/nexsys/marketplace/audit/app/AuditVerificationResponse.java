package com.nexsys.marketplace.audit.app;

import com.nexsys.marketplace.audit.domain.AuditVerification;

import java.time.Instant;

/** Resultado de {@code POST /api/v1/audit/verify} (WF-14). */
public record AuditVerificationResponse(
        boolean valid,
        long events,
        long lastSequence,
        long headSequence,
        Long brokenSequence,
        String reason,
        Instant verifiedAt) {

    public static AuditVerificationResponse from(AuditVerification verification) {
        return new AuditVerificationResponse(
                verification.valid(),
                verification.events(),
                verification.lastSequence(),
                verification.headSequence(),
                verification.brokenSequence(),
                verification.reason(),
                verification.verifiedAt());
    }
}
