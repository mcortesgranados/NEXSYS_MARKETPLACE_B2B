package com.nexsys.marketplace.pricing.app;

import com.nexsys.marketplace.pricing.domain.PriceList;
import com.nexsys.marketplace.pricing.domain.PriceListItem;
import com.nexsys.marketplace.pricing.domain.PriceRule;

import java.util.List;
import java.util.UUID;

/** Lista de precios con su revision, estado, items y reglas (WF-16). Importes como cadena decimal. */
public record PriceListResponse(
        UUID id,
        UUID manufacturerId,
        String name,
        String currency,
        String validFrom,
        String validTo,
        String status,
        int revision,
        UUID contractId,
        String partnerTier,
        boolean isPublic,
        List<Item> items,
        List<Rule> rules) {

    public record Item(UUID id, UUID skuId, String listPrice, int minimumQuantity, Integer termMonths,
                       String priceBasis, int priority) {

        public static Item from(PriceListItem item) {
            return new Item(item.getId(), item.getSkuId(), item.getListPrice().toPlainString(),
                    item.getMinimumQuantity(), item.getTermMonths(), item.getPriceBasis().name(), item.getPriority());
        }
    }

    public record Rule(UUID id, String ruleType, String scope, UUID scopeRef, String conditionsJson,
                       String adjustmentType, String value, int priority, boolean stackable, String validFrom,
                       String validTo) {

        public static Rule from(PriceRule rule) {
            return new Rule(rule.getId(), rule.getRuleType().name(), rule.getScope().name(), rule.getScopeRef(),
                    rule.getConditionsJson(), rule.getAdjustmentType().name(), rule.getValue().toPlainString(),
                    rule.getPriority(), rule.isStackable(),
                    rule.getValidFrom() == null ? null : rule.getValidFrom().toString(),
                    rule.getValidTo() == null ? null : rule.getValidTo().toString());
        }
    }

    public static PriceListResponse from(PriceList list, List<PriceRule> rules) {
        return new PriceListResponse(list.getId(), list.getManufacturerId(), list.getName(), list.getCurrency(),
                list.getValidFrom().toString(), list.getValidTo() == null ? null : list.getValidTo().toString(),
                list.getStatus().name(), list.getRevision(), list.getContractId(), list.getPartnerTier(),
                list.isPublic(),
                list.getItems().stream().map(Item::from).toList(),
                rules.stream().map(Rule::from).toList());
    }
}
