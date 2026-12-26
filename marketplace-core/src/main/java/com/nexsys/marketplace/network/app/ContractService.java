package com.nexsys.marketplace.network.app;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.network.domain.Contract;
import com.nexsys.marketplace.network.domain.ContractCommitment;
import com.nexsys.marketplace.network.domain.ContractCommitmentRepository;
import com.nexsys.marketplace.network.domain.ContractEvaluator;
import com.nexsys.marketplace.network.domain.ContractRepository;
import com.nexsys.marketplace.network.domain.ContractRule;
import com.nexsys.marketplace.network.domain.ContractRuleRepository;
import com.nexsys.marketplace.network.domain.ContractRuleScope;
import com.nexsys.marketplace.network.domain.ContractStatus;
import com.nexsys.marketplace.network.domain.ManufacturerRepository;
import com.nexsys.marketplace.network.domain.PartnerRepository;
import com.nexsys.marketplace.shared.audit.Audited;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.outbox.app.OutboxWriter;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Red comercial, contratos (WF-08): firma en {@code DRAFT}, reglas, compromisos, activacion (exige al
 * menos una regla), suspension, terminacion, consumo de compromisos, reglas aplicables por el
 * {@link ContractEvaluator} y vencimiento de los contratos {@code ACTIVE} con {@code validTo} pasado.
 *
 * <p>Eventos en el outbox: {@code ContractSigned}, {@code ContractActivated} y {@code ContractExpired};
 * cada comando deja {@code audit_event} via {@link Audited}. La fecha de negocio sale del {@link Clock}.</p>
 */
@Service
public class ContractService {

    private static final String AGGREGATE_TYPE = "Contract";
    private static final int EVENT_VERSION = 1;
    private static final int MAX_VALUE_JSON = 4000;

    private final ContractRepository contracts;
    private final ContractRuleRepository rules;
    private final ContractCommitmentRepository commitments;
    private final PartnerRepository partners;
    private final ManufacturerRepository manufacturers;
    private final ContractEvaluator evaluator;
    private final OutboxWriter outboxWriter;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public ContractService(ContractRepository contracts, ContractRuleRepository rules,
                           ContractCommitmentRepository commitments, PartnerRepository partners,
                           ManufacturerRepository manufacturers, ContractEvaluator evaluator,
                           OutboxWriter outboxWriter, ObjectMapper objectMapper, Clock clock) {
        this.contracts = contracts;
        this.rules = rules;
        this.commitments = commitments;
        this.partners = partners;
        this.manufacturers = manufacturers;
        this.evaluator = evaluator;
        this.outboxWriter = outboxWriter;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional
    @Audited(action = "ContractSigned", resourceType = "Contract")
    public ContractResponse sign(SignContractRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        partners.findById(request.partnerId())
                .filter(partner -> partner.getTenantId().equals(tenantId))
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Partner no encontrado"));
        manufacturers.findById(request.manufacturerId())
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Fabricante no encontrado"));
        Contract contract = Contract.sign(UUID.randomUUID(), tenantId, request.partnerId(), request.manufacturerId(),
                request.code(), request.type(), request.currency(), request.validFrom(), request.validTo(),
                request.paymentTerms(), request.creditLimit(), request.autoRenew());
        if (contracts.existsByCode(tenantId, contract.getCode())) {
            throw new DomainException(ErrorCode.CONFLICT, "Ya existe un contrato con el codigo " + contract.getCode());
        }
        Contract saved = contracts.save(contract);
        outboxWriter.append(tenantId, AGGREGATE_TYPE, saved.getId(), "ContractSigned", EVENT_VERSION,
                contractPayload(saved));
        return ContractResponse.from(saved, List.of(), List.of(), objectMapper);
    }

    @Transactional
    @Audited(action = "ContractRuleAdded", resourceType = "ContractRule")
    public ContractRuleResponse addRule(UUID contractId, AddContractRuleRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Contract contract = requireContract(tenantId, contractId);
        if (contract.getStatus() == ContractStatus.TERMINATED || contract.getStatus() == ContractStatus.EXPIRED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Un contrato " + contract.getStatus() + " no admite reglas nuevas");
        }
        ContractRule rule = ContractRule.define(UUID.randomUUID(), tenantId, contractId, request.ruleType(),
                request.scope() == null ? ContractRuleScope.MANUFACTURER : request.scope(), request.scopeRef(),
                valueToJson(request.value()), request.priority() == null ? 100 : request.priority(),
                request.stackable());
        if (rules.existsByTypeAndPriority(tenantId, contractId, rule.getRuleType(), rule.getPriority())) {
            throw new DomainException(ErrorCode.CONFLICT,
                    "Ya hay una regla " + rule.getRuleType() + " con prioridad " + rule.getPriority());
        }
        return ContractRuleResponse.from(rules.save(rule), objectMapper);
    }

    @Transactional
    @Audited(action = "ContractActivated", resourceType = "Contract")
    public ContractResponse activate(UUID contractId, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Contract contract = requireContract(tenantId, contractId);
        if (rules.findByContractId(tenantId, contractId).isEmpty()) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Un contrato sin reglas no se puede activar");
        }
        contract.activate();
        Contract saved = contracts.save(contract);
        outboxWriter.append(tenantId, AGGREGATE_TYPE, saved.getId(), "ContractActivated", EVENT_VERSION,
                contractPayload(saved));
        return withChildren(saved);
    }

    @Transactional
    @Audited(action = "ContractSuspended", resourceType = "Contract")
    public ContractResponse suspend(UUID contractId, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Contract contract = requireContract(tenantId, contractId);
        contract.suspend();
        return withChildren(contracts.save(contract));
    }

    @Transactional
    @Audited(action = "ContractTerminated", resourceType = "Contract")
    public ContractResponse terminate(UUID contractId, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Contract contract = requireContract(tenantId, contractId);
        contract.terminate();
        return withChildren(contracts.save(contract));
    }

    @Transactional
    @Audited(action = "ContractCommitmentOpened", resourceType = "ContractCommitment")
    public ContractCommitmentResponse openCommitment(UUID contractId, OpenCommitmentRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Contract contract = requireContract(tenantId, contractId);
        if (contract.getStatus() == ContractStatus.TERMINATED || contract.getStatus() == ContractStatus.EXPIRED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Un contrato " + contract.getStatus() + " no admite compromisos nuevos");
        }
        ContractCommitment commitment = ContractCommitment.open(UUID.randomUUID(), tenantId, contractId,
                request.periodStart(), request.periodEnd(), request.minimumQuantity(), request.minimumAmount(),
                request.currency());
        if (commitments.existsByPeriod(tenantId, contractId, commitment.getPeriodStart())) {
            throw new DomainException(ErrorCode.CONFLICT,
                    "Ya existe un compromiso para el periodo que empieza el " + commitment.getPeriodStart());
        }
        return ContractCommitmentResponse.from(commitments.save(commitment));
    }

    @Transactional
    @Audited(action = "ContractCommitmentConsumed", resourceType = "ContractCommitment")
    public ContractCommitmentResponse consume(UUID contractId, UUID commitmentId, ConsumeCommitmentRequest request,
                                              UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        requireContract(tenantId, contractId);
        ContractCommitment commitment = commitments.findById(tenantId, commitmentId)
                .filter(found -> found.getContractId().equals(contractId))
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Compromiso no encontrado"));
        commitment.consume(request.quantity(), request.amount());
        return ContractCommitmentResponse.from(commitments.save(commitment));
    }

    /** Reglas aplicables segun {@link ContractEvaluator}: contrato vigente en {@code onDate} (hoy por el reloj). */
    @Transactional(readOnly = true)
    public List<ApplicableRuleResponse> applicableRules(UUID partnerId, UUID manufacturerId, UUID skuId,
                                                        LocalDate onDate) {
        UUID tenantId = TenantContextHolder.require();
        partners.findById(partnerId)
                .filter(partner -> partner.getTenantId().equals(tenantId))
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Partner no encontrado"));
        LocalDate day = onDate == null ? LocalDate.now(clock) : onDate;
        return evaluator.applicableRules(partnerId, manufacturerId, skuId, day).stream()
                .map(rule -> ApplicableRuleResponse.from(rule, objectMapper))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ContractResponse> list(UUID partnerId) {
        UUID tenantId = TenantContextHolder.require();
        List<Contract> found = partnerId == null
                ? contracts.findAll(tenantId)
                : contracts.findByPartner(tenantId, partnerId);
        return found.stream().map(this::withChildren).toList();
    }

    /** Vence los contratos ACTIVE del tenant con {@code validTo} anterior a hoy y emite {@code ContractExpired}. */
    @Transactional
    @Audited(action = "ContractExpired", resourceType = "Contract")
    public ExpireDueResponse expireDue() {
        UUID tenantId = TenantContextHolder.require();
        LocalDate today = LocalDate.now(clock);
        int expired = 0;
        for (Contract contract : contracts.findActiveDue(tenantId, today)) {
            if (contract.expireIfDue(today)) {
                Contract saved = contracts.save(contract);
                outboxWriter.append(tenantId, AGGREGATE_TYPE, saved.getId(), "ContractExpired", EVENT_VERSION,
                        contractPayload(saved));
                expired++;
            }
        }
        return new ExpireDueResponse(expired, today.toString());
    }

    private ContractResponse withChildren(Contract contract) {
        return ContractResponse.from(contract,
                rules.findByContractId(contract.getTenantId(), contract.getId()),
                commitments.findByContractId(contract.getTenantId(), contract.getId()),
                objectMapper);
    }

    private Contract requireContract(UUID tenantId, UUID contractId) {
        return contracts.findById(tenantId, contractId)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Contrato no encontrado"));
    }

    private String valueToJson(JsonNode value) {
        if (value == null || !value.isObject()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "value debe ser un objeto JSON");
        }
        try {
            String json = objectMapper.writeValueAsString(value);
            if (json.length() > MAX_VALUE_JSON) {
                throw new DomainException(ErrorCode.VALIDATION_FAILED,
                        "value supera " + MAX_VALUE_JSON + " caracteres");
            }
            return json;
        } catch (JsonProcessingException unreadable) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "value no es un JSON valido");
        }
    }

    private static Map<String, Object> contractPayload(Contract contract) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("contractId", contract.getId().toString());
        payload.put("code", contract.getCode());
        payload.put("partnerId", contract.getPartnerId().toString());
        payload.put("manufacturerId", contract.getManufacturerId().toString());
        payload.put("type", contract.getType().name());
        payload.put("status", contract.getStatus().name());
        payload.put("currency", contract.getCurrency());
        payload.put("validFrom", contract.getValidFrom().toString());
        payload.put("validTo", contract.getValidTo().toString());
        return payload;
    }
}
