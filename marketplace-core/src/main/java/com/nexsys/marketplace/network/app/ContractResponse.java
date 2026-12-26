package com.nexsys.marketplace.network.app;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.network.domain.Contract;
import com.nexsys.marketplace.network.domain.ContractCommitment;
import com.nexsys.marketplace.network.domain.ContractRule;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Vista HTTP de un contrato con sus reglas y compromisos (WF-08). */
public record ContractResponse(UUID id, UUID partnerId, UUID manufacturerId, String code, String type, String status,
                               String currency, LocalDate validFrom, LocalDate validTo, int paymentTerms,
                               BigDecimal creditLimit, boolean autoRenew, Instant createdAt,
                               List<ContractRuleResponse> rules, List<ContractCommitmentResponse> commitments) {

    public static ContractResponse from(Contract contract, List<ContractRule> rules, List<ContractCommitment> commitments,
                                        ObjectMapper mapper) {
        return new ContractResponse(contract.getId(), contract.getPartnerId(), contract.getManufacturerId(),
                contract.getCode(), contract.getType().name(), contract.getStatus().name(), contract.getCurrency(),
                contract.getValidFrom(), contract.getValidTo(), contract.getPaymentTerms(), contract.getCreditLimit(),
                contract.isAutoRenew(), contract.getCreatedAt(),
                rules.stream().map(rule -> ContractRuleResponse.from(rule, mapper)).toList(),
                commitments.stream().map(ContractCommitmentResponse::from).toList());
    }
}

