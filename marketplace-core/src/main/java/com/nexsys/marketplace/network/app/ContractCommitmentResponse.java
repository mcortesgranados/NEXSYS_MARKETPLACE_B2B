package com.nexsys.marketplace.network.app;

import com.nexsys.marketplace.network.domain.ContractCommitment;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Vista HTTP de un compromiso con su consumo acumulado (WF-08). */
public record ContractCommitmentResponse(UUID id, UUID contractId, LocalDate periodStart, LocalDate periodEnd,
                                         Integer minimumQuantity, BigDecimal minimumAmount, String currency,
                                         int consumedQuantity, BigDecimal consumedAmount, String status,
                                         boolean reachedMinimum) {

    public static ContractCommitmentResponse from(ContractCommitment commitment) {
        return new ContractCommitmentResponse(commitment.getId(), commitment.getContractId(),
                commitment.getPeriodStart(), commitment.getPeriodEnd(), commitment.getMinimumQuantity(),
                commitment.getMinimumAmount(), commitment.getCurrency(), commitment.getConsumedQuantity(),
                commitment.getConsumedAmount(), commitment.getStatus().name(), commitment.reachedMinimum());
    }
}

