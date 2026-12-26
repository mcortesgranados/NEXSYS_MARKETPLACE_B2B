package com.nexsys.marketplace.network.app;

import com.nexsys.marketplace.network.domain.Partner;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Vista HTTP de un partner con su perfil de credito (WF-07). */
public record PartnerResponse(
        UUID id,
        UUID tenantId,
        String code,
        String legalName,
        String type,
        String tier,
        String status,
        String riskStatus,
        UUID parentId,
        String territory,
        String segment,
        BigDecimal creditLimit,
        String creditCurrency,
        int paymentTerms,
        boolean canOrder,
        Instant createdAt) {

    public static PartnerResponse from(Partner partner) {
        return new PartnerResponse(partner.getId(), partner.getTenantId(), partner.getCode(), partner.getLegalName(),
                partner.getType().name(), partner.getTier(), partner.getStatus().name(), partner.getRiskStatus().name(),
                partner.getParentId(), partner.getTerritory(), partner.getSegment(), partner.getCreditLimit(),
                partner.getCreditCurrency(), partner.getPaymentTerms(),
                partner.canOrder(partner.getCreditLimit(), partner.getCreditCurrency()), partner.getCreatedAt());
    }
}

