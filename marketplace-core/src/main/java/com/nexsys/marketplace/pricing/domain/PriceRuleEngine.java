package com.nexsys.marketplace.pricing.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Motor de reglas de precio (WF-16, 05 §4.2 paso 3): filtra las reglas vigentes en la fecha y aplicables
 * al SKU, las ordena por prioridad ascendente y, en empate, por especificidad (SKU &gt; PRODUCT &gt;
 * CATEGORY &gt; MANUFACTURER) con el id como ultimo desempate (el resultado no depende del orden de
 * entrada), y las aplica en secuencia: las {@code stackable} se apilan; la primera no apilable se aplica
 * y cierra su ambito (mismo scope y mismo scopeRef), de modo que las siguientes reglas de ese ambito se
 * omiten pero las de otro ambito o fabricante siguen aplicando. El resultado puede ser negativo: el piso
 * a 0 lo aplica {@link PricingEngine} en el paso 5.
 */
public final class PriceRuleEngine {

    public record AppliedRule(UUID ruleId, PriceRuleType ruleType, PriceRuleScope scope, String scopeRef,
                              String adjustment, String value, String discount, String resultAfter) {
    }

    public record Outcome(BigDecimal discountTotal, BigDecimal resultAfter, List<AppliedRule> applied,
                          List<UUID> blocked) {
    }

    private static final Comparator<PriceRule> ORDER = Comparator
            .comparingInt(PriceRule::getPriority)
            .thenComparing(Comparator.comparingInt((PriceRule rule) -> rule.getScope().specificity()).reversed())
            .thenComparing(rule -> rule.getId().toString());

    private PriceRuleEngine() {
    }

    /** Reglas vigentes en {@code onDate} y aplicables al contexto, ya ordenadas por precedencia. */
    public static List<PriceRule> applicableRules(List<PriceRule> rules, PriceContext context, LocalDate onDate) {
        List<PriceRule> applicable = new ArrayList<>();
        if (rules != null) {
            for (PriceRule rule : rules) {
                if (rule.isValidAt(onDate) && rule.appliesTo(context)) {
                    applicable.add(rule);
                }
            }
        }
        applicable.sort(ORDER);
        return applicable;
    }

    /** Aplica las reglas (ya ordenadas o sin ordenar: se ordenan aqui) sobre {@code base}. */
    public static Outcome apply(BigDecimal base, List<PriceRule> rules, PriceContext context) {
        BigDecimal running = base.setScale(4, RoundingMode.HALF_UP);
        BigDecimal discountTotal = BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);
        List<AppliedRule> applied = new ArrayList<>();
        List<UUID> blocked = new ArrayList<>();
        Set<String> closedScopes = new HashSet<>();
        List<PriceRule> ordered = new ArrayList<>(rules == null ? List.of() : rules);
        ordered.sort(ORDER);
        Set<UUID> seen = new LinkedHashSet<>();
        for (PriceRule rule : ordered) {
            if (!seen.add(rule.getId())) {
                continue;
            }
            if (closedScopes.contains(rule.scopeKey())) {
                blocked.add(rule.getId());
                continue;
            }
            BigDecimal discount = rule.discountFor(running, context.quantity());
            running = running.subtract(discount);
            discountTotal = discountTotal.add(discount);
            applied.add(new AppliedRule(rule.getId(), rule.getRuleType(), rule.getScope(),
                    rule.getScopeRef() == null ? null : rule.getScopeRef().toString(),
                    rule.getAdjustmentType().name(), rule.getValue().toPlainString(),
                    discount.toPlainString(), running.toPlainString()));
            if (!rule.isStackable()) {
                closedScopes.add(rule.scopeKey());
            }
        }
        return new Outcome(discountTotal.setScale(4, RoundingMode.HALF_UP), running, applied, blocked);
    }
}
