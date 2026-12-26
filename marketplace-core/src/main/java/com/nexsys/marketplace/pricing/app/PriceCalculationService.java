package com.nexsys.marketplace.pricing.app;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.pricing.domain.DiscountApproval;
import com.nexsys.marketplace.pricing.domain.DiscountApprovalRepository;
import com.nexsys.marketplace.pricing.domain.DiscountPolicy;
import com.nexsys.marketplace.pricing.domain.DiscountPolicyRepository;
import com.nexsys.marketplace.pricing.domain.PriceCalculation;
import com.nexsys.marketplace.pricing.domain.PriceCalculationRepository;
import com.nexsys.marketplace.pricing.domain.PriceContext;
import com.nexsys.marketplace.pricing.domain.PriceRule;
import com.nexsys.marketplace.pricing.domain.PriceRuleRepository;
import com.nexsys.marketplace.pricing.domain.PriceSource;
import com.nexsys.marketplace.pricing.domain.PriceSourcePort;
import com.nexsys.marketplace.pricing.domain.PricedSku;
import com.nexsys.marketplace.pricing.domain.PricingEngine;
import com.nexsys.marketplace.pricing.domain.PricingInputs;
import com.nexsys.marketplace.pricing.domain.PricingResult;
import com.nexsys.marketplace.shared.audit.Audited;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.outbox.app.OutboxWriter;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Calculo de precio (WF-15): resuelve el SKU publicado y la lista vigente (contrato -> tier -> publica),
 * delega la aritmetica en {@link PricingEngine} con el {@link Clock} inyectado, persiste el
 * {@link PriceCalculation} inmutable (nunca se actualiza ni se borra) y escribe {@code PriceCalculated}
 * en el outbox y {@code audit_event} ({@code @Audited}). Mismos insumos, misma version de lista y misma
 * fecha producen el mismo {@code inputsHash} y el mismo precio final.
 *
 * <p>Errores: SKU inexistente, inactivo o de producto no publicado -> {@code 404 NOT_FOUND}; partner
 * ajeno al tenant -> {@code 404 NOT_FOUND}; partner sin lista ni item aplicable -> {@code 422
 * PRICE_NOT_FOUND}; SKU de suscripcion o base por asiento/termino sin {@code termMonths} -> {@code 422
 * SUBSCRIPTION_TERM_REQUIRED}; cantidad o termino no positivos -> {@code 400 VALIDATION_FAILED}.</p>
 */
@Service
public class PriceCalculationService {

    private static final String AGGREGATE = "PriceCalculation";
    private static final int EVENT_VERSION = 1;

    private final PriceSourcePort priceSource;
    private final PriceCalculationRepository calculations;
    private final PriceRuleRepository priceRules;
    private final DiscountPolicyRepository discountPolicies;
    private final DiscountApprovalRepository discountApprovals;
    private final OutboxWriter outboxWriter;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public PriceCalculationService(PriceSourcePort priceSource, PriceCalculationRepository calculations,
                                   PriceRuleRepository priceRules, DiscountPolicyRepository discountPolicies,
                                   DiscountApprovalRepository discountApprovals, OutboxWriter outboxWriter,
                                   ObjectMapper objectMapper, Clock clock) {
        this.priceSource = priceSource;
        this.calculations = calculations;
        this.priceRules = priceRules;
        this.discountPolicies = discountPolicies;
        this.discountApprovals = discountApprovals;
        this.outboxWriter = outboxWriter;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional
    @Audited(action = "PriceCalculated", resourceType = "PriceCalculation")
    public PriceCalculationResponse calculate(PriceCalculationRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        if (!priceSource.partnerExists(tenantId, request.partnerId())) {
            throw new DomainException(ErrorCode.NOT_FOUND, "Partner no encontrado");
        }
        PricedSku sku = priceSource.findPricedSku(tenantId, request.skuId())
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND,
                        "SKU no encontrado o no publicado (debe estar ACTIVE en un producto PUBLISHED)"));
        Instant now = clock.instant();
        LocalDate asOf = LocalDate.now(clock);
        PricingInputs inputs = new PricingInputs(tenantId, request.partnerId(), request.skuId(),
                request.quantity(), request.termMonths());
        PriceSource source = priceSource.resolvePriceSource(tenantId, request.partnerId(), request.skuId(),
                        request.quantity(), request.termMonths(), asOf)
                .orElseThrow(() -> new DomainException(ErrorCode.PRICE_NOT_FOUND,
                        "No hay lista de precios vigente con un item aplicable para el SKU, el partner y la cantidad"));
        PriceContext context = priceSource.findPriceContext(tenantId, request.skuId(), request.quantity())
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND,
                        "SKU no encontrado o no publicado (debe estar ACTIVE en un producto PUBLISHED)"));
        List<PriceRule> rules = priceRules.findByPriceListId(tenantId, source.priceListId());
        List<DiscountPolicy> policies = discountPolicies.findActive(tenantId);
        PricingResult result = PricingEngine.calculate(inputs, sku, source, now, PricingEngine.DEFAULT_VALIDITY_TTL,
                asOf, rules, context, policies, ActorRoles.current());
        String breakdownJson = writeJson(result);
        PriceCalculation saved = calculations.save(PriceCalculation.record(tenantId, request.partnerId(),
                request.skuId(), request.quantity(), request.termMonths(), result, breakdownJson, now, asOf));
        outboxWriter.append(tenantId, AGGREGATE, saved.getId(), "PriceCalculated", EVENT_VERSION, payload(saved));
        UUID approvalId = null;
        if (result.requiresApproval()) {
            BigDecimal requestedPercent = requestedPercent(saved.getBasePrice(), result.requestedDiscountTotal());
            DiscountApproval approval = discountApprovals.save(DiscountApproval.request(tenantId, saved.getId(),
                    request.partnerId(), request.skuId(), requestedPercent,
                    result.effectiveCapPercent() == null ? requestedPercent : result.effectiveCapPercent(),
                    actorId, now));
            approvalId = approval.getId();
            Map<String, Object> approvalPayload = new LinkedHashMap<>();
            approvalPayload.put("approvalId", approval.getId().toString());
            approvalPayload.put("priceCalculationId", saved.getId().toString());
            approvalPayload.put("requestedDiscountPercent", requestedPercent.toPlainString());
            approvalPayload.put("allowedDiscountPercent", approval.getAllowedDiscountPercent().toPlainString());
            approvalPayload.put("status", approval.getStatus().name());
            outboxWriter.append(tenantId, "DiscountApproval", approval.getId(), "DiscountApprovalRequested", 1,
                    approvalPayload);
        }
        return PriceCalculationResponse.from(saved, readTree(saved.getBreakdownJson()), approvalId);
    }

    @Transactional(readOnly = true)
    public PriceCalculationResponse get(UUID id) {
        PriceCalculation calculation = load(id);
        return PriceCalculationResponse.from(calculation, readTree(calculation.getBreakdownJson()));
    }

    @Transactional(readOnly = true)
    public PriceExplanationResponse explain(UUID id) {
        PriceCalculation calculation = load(id);
        return PriceExplanationResponse.from(calculation, readTree(calculation.getBreakdownJson()));
    }

    private PriceCalculation load(UUID id) {
        UUID tenantId = TenantContextHolder.require();
        return calculations.findById(tenantId, id)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Calculo de precio no encontrado"));
    }

    private static BigDecimal requestedPercent(BigDecimal basePrice, BigDecimal requestedDiscount) {
        if (basePrice.signum() <= 0) {
            return BigDecimal.ZERO.setScale(4);
        }
        return requestedDiscount.multiply(BigDecimal.valueOf(100))
                .divide(basePrice, 4, java.math.RoundingMode.HALF_UP);
    }

    private static Map<String, Object> payload(PriceCalculation calculation) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("calculationId", calculation.getId().toString());
        payload.put("partnerId", calculation.getPartnerId().toString());
        payload.put("skuId", calculation.getSkuId().toString());
        payload.put("quantity", calculation.getQuantity());
        payload.put("termMonths", calculation.getTermMonths());
        payload.put("currency", calculation.getCurrency());
        payload.put("basePrice", calculation.getBasePrice().toPlainString());
        payload.put("discountTotal", calculation.getDiscountTotal().toPlainString());
        payload.put("finalPrice", calculation.getFinalPrice().toPlainString());
        payload.put("priceListId", calculation.getPriceListId() == null ? null : calculation.getPriceListId().toString());
        payload.put("priceListVersion", calculation.getPriceListVersion());
        payload.put("inputsHash", calculation.getInputsHash());
        payload.put("calculatedAt", calculation.getCalculatedAt().toString());
        payload.put("validUntil", calculation.getValidUntil() == null ? null : calculation.getValidUntil().toString());
        return payload;
    }

    private String writeJson(PricingResult result) {
        try {
            return objectMapper.writeValueAsString(result.steps());
        } catch (JsonProcessingException error) {
            throw new IllegalStateException("No se pudo serializar el desglose del precio", error);
        }
    }

    private JsonNode readTree(String json) {
        try {
            return objectMapper.readTree(json);
        } catch (JsonProcessingException error) {
            throw new IllegalStateException("Desglose de precio ilegible", error);
        }
    }
}
