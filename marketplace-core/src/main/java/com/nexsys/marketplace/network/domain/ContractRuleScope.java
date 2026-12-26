package com.nexsys.marketplace.network.domain;

/** Ambito de aplicacion de una regla (WF-08), de mayor a menor especificidad: SKU > PRODUCT > CATEGORY > MANUFACTURER. */
public enum ContractRuleScope {
    SKU(4),
    PRODUCT(3),
    CATEGORY(2),
    MANUFACTURER(1);

    private final int specificity;

    ContractRuleScope(int specificity) {
        this.specificity = specificity;
    }

    public int specificity() {
        return specificity;
    }
}

