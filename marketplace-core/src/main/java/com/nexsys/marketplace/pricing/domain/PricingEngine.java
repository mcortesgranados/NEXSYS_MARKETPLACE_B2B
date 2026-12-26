package com.nexsys.marketplace.pricing.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.Objects;

/**
 * Calculo determinista de precio (WF-15, 05 §4.2): funcion pura sobre {@link PricingInputs},
 * {@link PricedSku} y {@link PriceSource} con el reloj recibido. Produce siempre un desglose de
 * <b>7 pasos numerados</b>:
 *
 * <ol>
 *   <li><b>Lista</b> ({@code PRICE_LIST}): la lista vigente resuelta, su id, version y fin de vigencia.</li>
 *   <li><b>Base</b> ({@code BASE_PRICE}): {@code PER_UNIT} = listPrice x cantidad; {@code PER_SEAT} =
 *       listPrice x cantidad (asientos) x termMonths; {@code PER_TERM} = listPrice x cantidad. Un SKU de
 *       suscripcion/prueba sin termino, o una base por asiento/termino sin termino, es
 *       {@code 422 SUBSCRIPTION_TERM_REQUIRED}.</li>
 *   <li><b>Reglas</b> ({@code RULES}): en WF-15 no hay reglas configuradas (el motor de reglas y su
 *       precedencia llegan en WF-16); el paso se emite con efecto cero y lo dice.</li>
 *   <li><b>Tope y aprobacion</b> ({@code DISCOUNT_CAP}): en WF-15 no hay politica de descuento (WF-17);
 *       efecto cero.</li>
 *   <li><b>Piso</b> ({@code FLOOR}): si la aritmetica diera negativo, el precio final se limita a 0 y se
 *       marca {@code floorApplied} (la aritmetica intermedia usa {@code BigDecimal} firmado).</li>
 *   <li><b>Redondeo</b> ({@code ROUNDING}): {@code HALF_UP} a la escala de la moneda (unidades menores
 *       ISO 4217: 2 para COP/USD/EUR, 0 para JPY).</li>
 *   <li><b>Persistencia</b> ({@code PERSISTENCE}): {@code inputsHash} y {@code validUntil}.</li>
 * </ol>
 *
 * <p>{@code validUntil = min(fin de vigencia de la lista, calculadoEn + TTL)}; el TTL por defecto es de
 * 24 horas. El precio es anterior a impuestos (02 §4.3).</p>
 */
public final class PricingEngine {

    public static final Duration DEFAULT_VALIDITY_TTL = Duration.ofHours(24);
    private static final int AMOUNT_SCALE = 4;

    private PricingEngine() {
    }

    public static PricingResult calculate(PricingInputs inputs, PricedSku sku, PriceSource source, Instant now,
                                          Duration ttl) {
        return calculate(inputs, sku, source, now, ttl, LocalDate.ofInstant(now, ZoneOffset.UTC));
    }

    public static PricingResult calculate(PricingInputs inputs, PricedSku sku, PriceSource source, Instant now,
                                          Duration ttl, LocalDate asOf) {
        return calculate(inputs, sku, source, now, ttl, asOf, List.of(), null, List.of(), java.util.Set.of());
    }

    /** Igual que el anterior aplicando las {@code rules} de la lista con la precedencia de {@link PriceRuleEngine}. */
    public static PricingResult calculate(PricingInputs inputs, PricedSku sku, PriceSource source, Instant now,
                                          Duration ttl, LocalDate asOf, List<PriceRule> rules, PriceContext context) {
        return calculate(inputs, sku, source, now, ttl, asOf, rules, context, List.of(), java.util.Set.of());
    }

    /** Calculo completo: reglas (paso 3) y tope de descuento y aprobacion (paso 4, {@link DiscountCapEngine}). */
    public static PricingResult calculate(PricingInputs inputs, PricedSku sku, PriceSource source, Instant now,
                                          Duration ttl, LocalDate asOf, List<PriceRule> rules, PriceContext context,
                                          List<DiscountPolicy> policies, java.util.Set<String> actorRoles) {
        Objects.requireNonNull(inputs, "inputs");
        Objects.requireNonNull(sku, "sku");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(now, "now");
        Objects.requireNonNull(asOf, "asOf");
        Duration effectiveTtl = ttl == null ? DEFAULT_VALIDITY_TTL : ttl;

        if (sku.isSubscription() && inputs.termMonths() == null) {
            throw new DomainException(ErrorCode.SUBSCRIPTION_TERM_REQUIRED,
                    "Un SKU de suscripcion exige termMonths");
        }
        if (source.basis() != PriceBasis.PER_UNIT && inputs.termMonths() == null) {
            throw new DomainException(ErrorCode.SUBSCRIPTION_TERM_REQUIRED,
                    "La base " + source.basis() + " exige termMonths");
        }
        Currency currency = Currency.getInstance(source.currency());
        BigDecimal listPrice = source.listPrice().setScale(AMOUNT_SCALE, RoundingMode.HALF_UP);
        BigDecimal quantity = BigDecimal.valueOf(inputs.quantity());

        // Paso 1: lista (ya resuelta por PriceSourcePort).
        String priceListDetail = "priceListId=" + source.priceListId() + "; version=" + source.priceListVersion()
                + "; validTo=" + source.validTo();

        // Paso 2: precio base segun la base del item.
        BigDecimal basePrice = switch (source.basis()) {
            case PER_UNIT -> listPrice.multiply(quantity);
            case PER_SEAT -> listPrice.multiply(quantity).multiply(BigDecimal.valueOf(inputs.termMonths()));
            case PER_TERM -> listPrice.multiply(quantity);
        };
        basePrice = basePrice.setScale(AMOUNT_SCALE, RoundingMode.HALF_UP);
        String basisRate = switch (source.basis()) {
            case PER_UNIT -> "PER_UNIT x " + inputs.quantity();
            case PER_SEAT -> "PER_SEAT x " + inputs.quantity() + " x " + inputs.termMonths() + "m";
            case PER_TERM -> "PER_TERM x " + inputs.quantity();
        };
        String baseDetail = "itemId=" + source.itemId() + "; minimumQuantity=" + source.minimumQuantity()
                + "; basis=" + source.basis();

        // Paso 3: reglas de precio vigentes y aplicables (WF-16), en la precedencia de PriceRuleEngine.
        List<PriceRule> applicable = PriceRuleEngine.applicableRules(rules, context, asOf);
        PriceRuleEngine.Outcome outcome = PriceRuleEngine.apply(basePrice, applicable, context);
        BigDecimal afterRules = outcome.resultAfter();
        String rulesDetail = rulesDetail(outcome);
        String rulesFingerprint = rulesFingerprint(outcome);
        // Paso 4: tope y aprobacion (WF-17): DiscountCapEngine limita el descuento al tope efectivo.
        DiscountCapEngine.CapDecision cap = DiscountCapEngine.decide(basePrice, outcome.discountTotal(), policies,
                actorRoles, inputs.partnerId(), context == null ? null : context.manufacturerId());
        BigDecimal afterCaps = cap.resultAfter();
        BigDecimal discountTotal = cap.allowedDiscountTotal();
        String capDetail = (cap.policyApplied() ? "Tope " + cap.effectiveCapPercent().toPlainString() + "%; umbral "
                + cap.thresholdPercent().toPlainString() + "%; " : "Sin politica aplicable; ")
                + (cap.capped() ? "descuento limitado al tope; " : "")
                + (cap.requiresApproval() ? "requiere aprobacion" : "sin aprobacion");

        // Paso 5: piso con aritmetica firmada antes de construir el Money final.
        boolean floorApplied = afterCaps.signum() < 0;
        BigDecimal floored = floorApplied ? BigDecimal.ZERO.setScale(AMOUNT_SCALE, RoundingMode.HALF_UP) : afterCaps;

        // Paso 6: redondeo a la unidad menor de la moneda.
        int minorUnits = Math.max(currency.getDefaultFractionDigits(), 0);
        BigDecimal finalPrice = floored.setScale(minorUnits, RoundingMode.HALF_UP);

        // Paso 7: persistencia (hash de entradas y vigencia).
        Instant byTtl = now.plus(effectiveTtl);
        Instant byList = source.validTo() == null ? byTtl
                : source.validTo().plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant validUntil = byList.isBefore(byTtl) ? byList : byTtl;
        String inputsHash = InputsHash.compute(inputs.tenantId(), inputs.partnerId(), inputs.skuId(),
                inputs.quantity(), inputs.termMonths(), asOf, source.priceListId(), source.priceListVersion(),
                source.currency(), rulesFingerprint);

        List<PricingStep> steps = new ArrayList<>(7);
        steps.add(new PricingStep(1, "PRICE_LIST", "Lista de precios", "", "", source.priceListName(), priceListDetail));
        steps.add(new PricingStep(2, "BASE_PRICE", "Precio base", listPrice.toPlainString(), basisRate,
                basePrice.toPlainString(), baseDetail));
        steps.add(new PricingStep(3, "RULES", "Reglas de precio", basePrice.toPlainString(),
                String.valueOf(outcome.applied().size()), afterRules.toPlainString(), rulesDetail));
        steps.add(new PricingStep(4, "DISCOUNT_CAP", "Tope y aprobacion", afterRules.toPlainString(),
                cap.effectiveCapPercent().toPlainString(), afterCaps.toPlainString(), capDetail));
        steps.add(new PricingStep(5, "FLOOR", "Piso de precio", afterCaps.toPlainString(), "0",
                floored.toPlainString(), floorApplied ? "Piso aplicado: el precio final se limita a 0" : "Sin piso"));
        steps.add(new PricingStep(6, "ROUNDING", "Redondeo", floored.toPlainString(), String.valueOf(minorUnits),
                finalPrice.toPlainString(), "HALF_UP a " + minorUnits + " decimales (" + source.currency() + ")"));
        steps.add(new PricingStep(7, "PERSISTENCE", "Persistencia", finalPrice.toPlainString(), "",
                finalPrice.toPlainString(), "inputsHash=" + inputsHash + "; validUntil=" + validUntil));

        return new PricingResult(source.priceListId(), source.priceListName(), source.priceListVersion(),
                source.currency(), basePrice, discountTotal, finalPrice, inputsHash, validUntil, floorApplied, steps,
                outcome.discountTotal(), cap.requiresApproval(), cap.effectiveCapPercent(), cap.capped());
    }
    private static String rulesDetail(PriceRuleEngine.Outcome outcome) {
        if (outcome.applied().isEmpty()) {
            return outcome.blocked().isEmpty() ? "Sin reglas vigentes aplicables"
                    : "Reglas omitidas por ambito cerrado: " + outcome.blocked().size();
        }
        StringBuilder detail = new StringBuilder("Reglas aplicadas: ");
        for (PriceRuleEngine.AppliedRule rule : outcome.applied()) {
            detail.append(rule.ruleId()).append(" (").append(rule.ruleType()).append(' ').append(rule.scope())
                    .append(' ').append(rule.adjustment()).append(' ').append(rule.value()).append(" -> -")
                    .append(rule.discount()).append(" = ").append(rule.resultAfter()).append("); ");
        }
        if (!outcome.blocked().isEmpty()) {
            detail.append("omitidas por ambito cerrado: ").append(outcome.blocked().size());
        }
        return detail.toString().trim();
    }

    private static String rulesFingerprint(PriceRuleEngine.Outcome outcome) {
        if (outcome.applied().isEmpty()) {
            return "rules:none";
        }
        return "rules:" + outcome.applied().stream().map(rule -> rule.ruleId().toString()).sorted()
                .reduce((left, right) -> left + "," + right).orElse("");
    }
}