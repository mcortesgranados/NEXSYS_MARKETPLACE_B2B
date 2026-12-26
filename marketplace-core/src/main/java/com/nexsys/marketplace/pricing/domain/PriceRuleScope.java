package com.nexsys.marketplace.pricing.domain;

/**
 * Ambito de una regla de precio (WF-16) con su especificidad: SKU 4 &gt; PRODUCT 3 &gt; CATEGORY 2 &gt;
 * MANUFACTURER 1, el mismo desempate que ContractRule de WF-08.
 */
public enum PriceRuleScope {
    MANUFACTURER(1),
    CATEGORY(2),
    PRODUCT(3),
    SKU(4);

    private final int specificity;

    PriceRuleScope(int specificity) {
        this.specificity = specificity;
    }

    public int specificity() {
        return specificity;
    }
}
