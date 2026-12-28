package com.nexsys.marketplace.billing.app;

import com.nexsys.marketplace.billing.domain.CreditNote;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record CreditNoteResponse(
        UUID id,
        String reason,
        BigDecimal amount,
        String currency,
        String status,
        Instant issuedAt
) {

    public static CreditNoteResponse from(CreditNote note) {
        return new CreditNoteResponse(
                note.getId(),
                note.getReason(),
                note.getAmount(),
                note.getCurrency(),
                note.getStatus().name(),
                note.getIssuedAt()
        );
    }
}
