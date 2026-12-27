package com.nexsys.marketplace.ordering.app;

import com.nexsys.marketplace.ordering.domain.Quote;
import com.nexsys.marketplace.ordering.domain.QuoteVersion;

import java.util.List;
import java.util.UUID;

public record QuoteResponse(UUID id, int number, UUID partnerId, UUID endCustomerId, String currency, String status,
                            int currentVersion, String createdAt, UUID versionId, int versionNumber,
                            String versionStatus, String subtotal, String discountTotal, String taxTotal,
                            String total, String validUntil, String snapshotHash, List<QuoteLineResponse> lines) {

    public static QuoteResponse from(Quote quote, QuoteVersion version, List<QuoteLineResponse> lines) {
        return new QuoteResponse(quote.getId(), quote.getNumber(), quote.getPartnerId(), quote.getEndCustomerId(),
                quote.getCurrency(), quote.getStatus().name(), quote.getCurrentVersion(), quote.getCreatedAt().toString(),
                version.getId(), version.getVersionNumber(), version.getStatus().name(), version.getSubtotal().toPlainString(),
                version.getDiscountTotal().toPlainString(), version.getTaxTotal().toPlainString(),
                version.getTotal().toPlainString(), version.getValidUntil().toString(), version.getSnapshotHash(), lines);
    }
}
