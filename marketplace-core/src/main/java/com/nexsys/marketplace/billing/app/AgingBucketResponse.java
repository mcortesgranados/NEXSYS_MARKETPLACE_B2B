package com.nexsys.marketplace.billing.app;

import java.math.BigDecimal;

public record AgingBucketResponse(
        String bucket,
        int invoiceCount,
        BigDecimal totalBalance
) {
}
