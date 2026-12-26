package com.nexsys.marketplace.network.domain;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Evaluador de contratos (WF-08): {@code applicableRules(partnerId, manufacturerId, skuId, onDate)}
 * devuelve las reglas de los contratos {@code ACTIVE} y vigentes en {@code onDate} para ese partner y
 * fabricante, que aplican al SKU, ordenadas por prioridad (menor numero primero) y, a igual prioridad,
 * por especificidad (SKU &gt; PRODUCT &gt; CATEGORY &gt; MANUFACTURER) y por id como desempate estable.
 * Un contrato vencido (u {@code onDate} fuera de vigencia) no aporta reglas.
 */
public class ContractEvaluator {

    private final ContractRepository contracts;
    private final ContractRuleRepository rules;

    public ContractEvaluator(ContractRepository contracts, ContractRuleRepository rules) {
        this.contracts = contracts;
        this.rules = rules;
    }

    public List<ContractRule> applicableRules(UUID partnerId, UUID manufacturerId, UUID skuId, LocalDate onDate) {
        List<ContractRule> applicable = new ArrayList<>();
        for (Contract contract : contracts.findByPartnerAndManufacturer(partnerId, manufacturerId)) {
            if (!contract.isEffectiveAt(onDate)) {
                continue;
            }
            for (ContractRule rule : rules.findByContractId(contract.getTenantId(), contract.getId())) {
                if (rule.appliesTo(skuId)) {
                    applicable.add(rule);
                }
            }
        }
        applicable.sort(Comparator
                .comparingInt(ContractRule::getPriority)
                .thenComparing(Comparator.comparingInt(ContractRule::specificity).reversed())
                .thenComparing(rule -> rule.getId().toString()));
        return applicable;
    }
}

