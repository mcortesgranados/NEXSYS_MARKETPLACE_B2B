package com.nexsys.marketplace.billing.app;

import com.nexsys.marketplace.billing.domain.PaymentAllocation;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PaymentResponse(
        UUID id,
        String paymentReference,
        BigDecimal amount,
        Instant allocatedAt
) {

    public static PaymentResponse from(PaymentAllocation payment) {
        return new PaymentResponse(
                payment.getId(),
                payment.getPaymentReference(),
                payment.getAmount(),
                payment.getAllocatedAt()
        );
    }
}
