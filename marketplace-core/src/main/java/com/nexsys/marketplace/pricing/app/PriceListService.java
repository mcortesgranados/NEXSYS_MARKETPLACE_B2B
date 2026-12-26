package com.nexsys.marketplace.pricing.app;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.pricing.domain.PriceList;
import com.nexsys.marketplace.pricing.domain.PriceListItem;
import com.nexsys.marketplace.pricing.domain.PriceListRepository;
import com.nexsys.marketplace.pricing.domain.PriceRule;
import com.nexsys.marketplace.pricing.domain.PriceRuleRepository;
import com.nexsys.marketplace.shared.audit.Audited;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.outbox.app.OutboxWriter;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Administracion de listas de precios y sus reglas (WF-16): alta en DRAFT, items, reglas, publicacion
 * (ACTIVE + {@code PriceListPublished} en outbox) y revision. Una lista publicada o inactiva no se edita
 * ({@code 409 ILLEGAL_STATE_TRANSITION}): {@link #revise(UUID, UUID)} desactiva la ACTIVE y crea un DRAFT
 * con {@code revision + 1} copiando items y reglas; al publicarlo pasa a ser la version vigente.
 */
@Service
public class PriceListService {

    private static final String AGGREGATE = "PriceList";
    private static final int EVENT_VERSION = 1;

    private final PriceListRepository priceLists;
    private final PriceRuleRepository priceRules;
    private final OutboxWriter outboxWriter;
    private final ObjectMapper objectMapper;

    public PriceListService(PriceListRepository priceLists, PriceRuleRepository priceRules,
                            OutboxWriter outboxWriter, ObjectMapper objectMapper) {
        this.priceLists = priceLists;
        this.priceRules = priceRules;
        this.outboxWriter = outboxWriter;
        this.objectMapper = objectMapper;
    }

    @Transactional
    @Audited(action = "PriceListCreated", resourceType = "PriceList")
    public PriceListResponse create(CreatePriceListRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        PriceList list = PriceList.create(tenantId, request.manufacturerId(), request.name(), request.currency(),
                request.validFrom(), request.validTo());
        if (request.contractId() != null) {
            list.assignContract(request.contractId());
        }
        if (request.partnerTier() != null) {
            list.assignPartnerTier(request.partnerTier());
        }
        if (request.isPublic()) {
            list.makePublic();
        }
        PriceList saved = priceLists.save(list);
        return PriceListResponse.from(saved, List.of());
    }

    @Transactional
    @Audited(action = "PriceListItemAdded", resourceType = "PriceList")
    public PriceListResponse addItem(UUID listId, AddPriceListItemRequest request, UUID actorId) {
        PriceList list = load(listId);
        list.addItem(PriceListItem.create(request.skuId(), request.listPrice(), request.minimumQuantity(),
                request.termMonths(), request.priceBasis(), request.priority()));
        PriceList saved = priceLists.save(list);
        return PriceListResponse.from(saved, priceRules.findByPriceListId(saved.getTenantId(), saved.getId()));
    }

    @Transactional
    @Audited(action = "PriceRuleAdded", resourceType = "PriceList")
    public PriceListResponse addRule(UUID listId, AddPriceRuleRequest request, UUID actorId) {
        PriceList list = load(listId);
        list.ensureEditable();
        PriceRule rule = PriceRule.create(list.getTenantId(), list.getId(), request.ruleType(), request.scope(),
                request.scopeRef(), conditionsJson(request), request.adjustmentType(), request.value(),
                request.priority(), request.stackable(), request.validFrom(), request.validTo());
        priceRules.save(rule);
        return PriceListResponse.from(list, priceRules.findByPriceListId(list.getTenantId(), list.getId()));
    }

    @Transactional
    @Audited(action = "PriceListPublished", resourceType = "PriceList")
    public PriceListResponse publish(UUID listId, UUID actorId) {
        PriceList list = load(listId);
        list.activate();
        PriceList saved = priceLists.save(list);
        List<PriceRule> rules = priceRules.findByPriceListId(saved.getTenantId(), saved.getId());
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("priceListId", saved.getId().toString());
        payload.put("manufacturerId", saved.getManufacturerId().toString());
        payload.put("revision", saved.getRevision());
        payload.put("currency", saved.getCurrency());
        payload.put("itemCount", saved.getItems().size());
        payload.put("ruleCount", rules.size());
        payload.put("contractId", saved.getContractId() == null ? null : saved.getContractId().toString());
        payload.put("partnerTier", saved.getPartnerTier());
        payload.put("public", saved.isPublic());
        outboxWriter.append(saved.getTenantId(), AGGREGATE, saved.getId(), "PriceListPublished", EVENT_VERSION,
                payload);
        return PriceListResponse.from(saved, rules);
    }

    @Transactional
    @Audited(action = "PriceListRevised", resourceType = "PriceList")
    public PriceListResponse revise(UUID listId, UUID actorId) {
        PriceList current = load(listId);
        PriceList draft = current.revisedCopy();
        current.deactivate();
        priceLists.save(current);
        PriceList savedDraft = priceLists.save(draft);
        List<PriceRule> copied = new ArrayList<>();
        for (PriceRule rule : priceRules.findByPriceListId(current.getTenantId(), current.getId())) {
            copied.add(priceRules.save(PriceRule.create(savedDraft.getTenantId(), savedDraft.getId(),
                    rule.getRuleType(), rule.getScope(), rule.getScopeRef(), rule.getConditionsJson(),
                    rule.getAdjustmentType(), rule.getValue(), rule.getPriority(), rule.isStackable(),
                    rule.getValidFrom(), rule.getValidTo())));
        }
        return PriceListResponse.from(savedDraft, copied);
    }

    @Transactional(readOnly = true)
    public PriceListResponse get(UUID listId) {
        PriceList list = load(listId);
        return PriceListResponse.from(list, priceRules.findByPriceListId(list.getTenantId(), list.getId()));
    }

    private PriceList load(UUID listId) {
        UUID tenantId = TenantContextHolder.require();
        PriceList list = priceLists.findById(listId)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Lista de precios no encontrada"));
        if (!list.getTenantId().equals(tenantId)) {
            throw new DomainException(ErrorCode.NOT_FOUND, "Lista de precios no encontrada");
        }
        return list;
    }

    private String conditionsJson(AddPriceRuleRequest request) {
        if (request.conditions() == null || request.conditions().isNull() || request.conditions().isMissingNode()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(request.conditions());
        } catch (JsonProcessingException error) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "conditions no es JSON valido");
        }
    }
}
