package com.nexsys.marketplace.network.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WF-08: reglas del dominio de contratos. Transiciones ({@code EXPIRED → ACTIVE} es {@code 409}), vencimiento
 * por fecha, compromiso que solo acumula y no decrece (marca {@code MET} al alcanzar el minimo), y el orden
 * determinista del {@link ContractEvaluator} (prioridad, especificidad y id) sin reglas de un contrato vencido.
 */
class ContractTest {

    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID PARTNER = UUID.randomUUID();
    private static final UUID MANUFACTURER = UUID.randomUUID();
    private static final LocalDate FROM = LocalDate.of(2026, 1, 1);
    private static final LocalDate TO = LocalDate.of(2026, 12, 31);

    private static Contract draft(String code) {
        return Contract.sign(UUID.randomUUID(), TENANT, PARTNER, MANUFACTURER, code, ContractType.FRAMEWORK,
                "COP", FROM, TO, 30, new BigDecimal("5000000"), false);
    }

    @Test
    void transiciones_validas_y_expired_o_terminated_no_vuelven_a_active() {
        Contract contract = draft("ctr-001");
        assertThat(contract.getStatus()).isEqualTo(ContractStatus.DRAFT);
        assertThat(contract.getCode()).isEqualTo("CTR-001");

        contract.activate();
        assertThat(contract.getStatus()).isEqualTo(ContractStatus.ACTIVE);

        contract.suspend();
        assertThat(contract.getStatus()).isEqualTo(ContractStatus.SUSPENDED);

        contract.activate();
        assertThat(contract.getStatus()).isEqualTo(ContractStatus.ACTIVE);

        contract.terminate();
        assertThat(contract.getStatus()).isEqualTo(ContractStatus.TERMINATED);
        assertThatThrownBy(contract::activate)
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION);
        assertThatThrownBy(contract::terminate)
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION);

        // Un contrato vencido por fecha tampoco vuelve a ACTIVE.
        Contract expired = draft("CTR-002");
        expired.activate();
        assertThat(expired.expireIfDue(TO.plusDays(1))).isTrue();
        assertThat(expired.getStatus()).isEqualTo(ContractStatus.EXPIRED);
        assertThatThrownBy(expired::activate)
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION);
    }

    @Test
    void solo_un_contrato_active_se_suspende_o_vence_y_la_vigencia_incluye_los_extremos() {
        Contract contract = draft("CTR-003");

        assertThatThrownBy(contract::suspend)
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION);
        assertThat(contract.expireIfDue(TO.plusYears(1))).isFalse();

        contract.activate();
        assertThat(contract.isEffectiveAt(FROM)).isTrue();
        assertThat(contract.isEffectiveAt(TO)).isTrue();
        assertThat(contract.isEffectiveAt(FROM.minusDays(1))).isFalse();
        assertThat(contract.isEffectiveAt(TO.plusDays(1))).isFalse();
        assertThat(contract.expireIfDue(TO)).isFalse();
        assertThat(contract.getStatus()).isEqualTo(ContractStatus.ACTIVE);
        assertThat(contract.expireIfDue(TO.plusDays(1))).isTrue();
        assertThat(contract.getStatus()).isEqualTo(ContractStatus.EXPIRED);
        assertThat(contract.isEffectiveAt(FROM)).isFalse();
    }

    @Test
    void la_firma_valida_vigencia_moneda_y_limite() {
        assertThatThrownBy(() -> Contract.sign(UUID.randomUUID(), TENANT, PARTNER, MANUFACTURER, "CTR-X",
                ContractType.FRAMEWORK, "COP", TO, FROM, 30, BigDecimal.ONE, false))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.VALIDATION_FAILED);
        assertThatThrownBy(() -> Contract.sign(UUID.randomUUID(), TENANT, PARTNER, MANUFACTURER, "CTR-X",
                ContractType.FRAMEWORK, "COP", FROM, TO, 30, new BigDecimal("-1"), false))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> Contract.sign(UUID.randomUUID(), TENANT, PARTNER, MANUFACTURER, "CTR-X",
                ContractType.FRAMEWORK, "PESOS", FROM, TO, 30, BigDecimal.ONE, false))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void la_regla_exige_scope_ref_salvo_para_el_fabricante_y_ordena_por_especificidad() {
        UUID contractId = UUID.randomUUID();
        UUID sku = UUID.randomUUID();
        UUID otroSku = UUID.randomUUID();

        ContractRule deFabricante = ContractRule.define(UUID.randomUUID(), TENANT, contractId, ContractRuleType.PRICE_LIST,
                ContractRuleScope.MANUFACTURER, UUID.randomUUID(), "{\"list\":\"GOLD\"}", 100, false);
        assertThat(deFabricante.getScopeRef()).isNull();
        assertThat(deFabricante.appliesTo(sku)).isTrue();
        assertThat(deFabricante.appliesTo(null)).isTrue();

        ContractRule deSku = ContractRule.define(UUID.randomUUID(), TENANT, contractId, ContractRuleType.DISCOUNT,
                ContractRuleScope.SKU, sku, "{\"percent\":12}", 100, true);
        assertThat(deSku.specificity()).isEqualTo(4);
        assertThat(deFabricante.specificity()).isEqualTo(1);
        assertThat(deSku.appliesTo(sku)).isTrue();
        assertThat(deSku.appliesTo(otroSku)).isFalse();
        assertThat(deSku.appliesTo(null)).isFalse();

        assertThatThrownBy(() -> ContractRule.define(UUID.randomUUID(), TENANT, contractId, ContractRuleType.DISCOUNT,
                ContractRuleScope.SKU, null, "{\"percent\":12}", 100, true))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.VALIDATION_FAILED);
        assertThatThrownBy(() -> ContractRule.define(UUID.randomUUID(), TENANT, contractId, ContractRuleType.DISCOUNT,
                ContractRuleScope.MANUFACTURER, null, "no-json", 100, true))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void el_compromiso_acumula_no_decrece_y_marca_met_al_alcanzar_el_minimo() {
        ContractCommitment commitment = ContractCommitment.open(UUID.randomUUID(), TENANT, UUID.randomUUID(),
                FROM, FROM.plusMonths(3), 10, new BigDecimal("1000000"), "cop");

        assertThat(commitment.getStatus()).isEqualTo(CommitmentStatus.OPEN);
        assertThat(commitment.reachedMinimum()).isFalse();

        commitment.consume(4, new BigDecimal("400000"));
        commitment.consume(3, new BigDecimal("300000"));
        assertThat(commitment.getConsumedQuantity()).isEqualTo(7);
        assertThat(commitment.getConsumedAmount()).isEqualByComparingTo("700000");
        assertThat(commitment.getStatus()).isEqualTo(CommitmentStatus.OPEN);

        // Alcanza el minimo de monto (no el de cantidad): MET y el consumo sigue acumulando sin decrecer.
        commitment.consume(0, new BigDecimal("300000"));
        assertThat(commitment.getStatus()).isEqualTo(CommitmentStatus.MET);
        assertThat(commitment.reachedMinimum()).isTrue();
        assertThat(commitment.getConsumedQuantity()).isEqualTo(7);
        assertThat(commitment.getConsumedAmount()).isEqualByComparingTo("1000000");

        commitment.consume(2, new BigDecimal("1"));
        assertThat(commitment.getConsumedQuantity()).isEqualTo(9);
        assertThat(commitment.getConsumedAmount()).isEqualByComparingTo("1000001");
        assertThat(commitment.getStatus()).isEqualTo(CommitmentStatus.MET);

        // Un consumo negativo es 400; nada cambia.
        assertThatThrownBy(() -> commitment.consume(-1, BigDecimal.ZERO))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.VALIDATION_FAILED);
        assertThatThrownBy(() -> commitment.consume(1, new BigDecimal("-0.01")))
                .isInstanceOf(DomainException.class);
        assertThat(commitment.getConsumedQuantity()).isEqualTo(9);
    }

    @Test
    void el_compromiso_cerrado_rechaza_consumo_y_exige_un_minimo() {
        ContractCommitment commitment = ContractCommitment.open(UUID.randomUUID(), TENANT, UUID.randomUUID(),
                FROM, FROM.plusMonths(1), 5, null, "COP");
        assertThat(commitment.getStatus()).isEqualTo(CommitmentStatus.OPEN);

        commitment.consume(4, BigDecimal.ZERO);
        assertThat(commitment.getStatus()).isEqualTo(CommitmentStatus.OPEN);
        commitment.consume(1, BigDecimal.ZERO);
        assertThat(commitment.getStatus()).isEqualTo(CommitmentStatus.MET);

        setStatus(commitment, CommitmentStatus.CLOSED);
        assertThatThrownBy(() -> commitment.consume(1, BigDecimal.ZERO))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION);

        assertThatThrownBy(() -> ContractCommitment.open(UUID.randomUUID(), TENANT, UUID.randomUUID(),
                FROM, FROM.plusMonths(1), null, null, "COP"))
                .isInstanceOf(DomainException.class)
                .extracting(error -> ((DomainException) error).errorCode())
                .isEqualTo(ErrorCode.VALIDATION_FAILED);
        assertThatThrownBy(() -> ContractCommitment.open(UUID.randomUUID(), TENANT, UUID.randomUUID(),
                FROM, FROM, 5, null, "COP"))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void el_evaluador_ordena_por_prioridad_especificidad_e_id_e_ignora_contratos_vencidos() {
        UUID sku = UUID.randomUUID();
        UUID otroSku = UUID.randomUUID();

        Contract vigente = Contract.sign(UUID.randomUUID(), TENANT, PARTNER, MANUFACTURER, "CTR-A",
                ContractType.FRAMEWORK, "COP", FROM, TO, 30, BigDecimal.ONE, false);
        vigente.activate();

        // Mismo partner y fabricante, pero vencido en la fecha consultada: no aporta reglas.
        Contract vencido = Contract.sign(UUID.randomUUID(), TENANT, PARTNER, MANUFACTURER, "CTR-B",
                ContractType.PROMOTION, "COP", FROM.minusYears(1), FROM.minusDays(1), 30, BigDecimal.ONE, false);
        vencido.activate();

        // Suspendido: tampoco aporta reglas.
        Contract suspendido = Contract.sign(UUID.randomUUID(), TENANT, PARTNER, MANUFACTURER, "CTR-C",
                ContractType.FRAMEWORK, "COP", FROM, TO, 30, BigDecimal.ONE, false);
        suspendido.activate();
        suspendido.suspend();

        List<ContractRule> reglas = List.of(
                // prioridad 10: SKU(4) > PRODUCT(3) > CATEGORY(2) > MANUFACTURER(1)
                regla(vigente, "00000000-0000-0000-0000-000000000004", ContractRuleType.PAYMENT_TERM,
                        ContractRuleScope.MANUFACTURER, null, 10),
                regla(vigente, "00000000-0000-0000-0000-000000000003", ContractRuleType.TERRITORY,
                        ContractRuleScope.CATEGORY, sku, 10),
                regla(vigente, "00000000-0000-0000-0000-000000000002", ContractRuleType.COMMITMENT,
                        ContractRuleScope.PRODUCT, sku, 10),
                regla(vigente, "00000000-0000-0000-0000-000000000001", ContractRuleType.DISCOUNT,
                        ContractRuleScope.SKU, sku, 10),
                // prioridad menor primero, aunque su ambito sea menos especifico
                regla(vigente, "00000000-0000-0000-0000-000000000009", ContractRuleType.PRICE_LIST,
                        ContractRuleScope.MANUFACTURER, null, 5),
                // empate de prioridad y especificidad: decide el id
                regla(vigente, "00000000-0000-0000-0000-0000000000b2", ContractRuleType.TERRITORY,
                        ContractRuleScope.MANUFACTURER, null, 20),
                regla(vigente, "00000000-0000-0000-0000-0000000000a1", ContractRuleType.PAYMENT_TERM,
                        ContractRuleScope.MANUFACTURER, null, 20),
                // de otro SKU: no aplica
                regla(vigente, "00000000-0000-0000-0000-0000000000ff", ContractRuleType.DISCOUNT,
                        ContractRuleScope.SKU, otroSku, 1),
                // reglas de contratos que no rigen en la fecha
                regla(vencido, "00000000-0000-0000-0000-0000000000c1", ContractRuleType.DISCOUNT,
                        ContractRuleScope.SKU, sku, 0),
                regla(suspendido, "00000000-0000-0000-0000-0000000000c2", ContractRuleType.DISCOUNT,
                        ContractRuleScope.SKU, sku, 0)
        );

        ContractEvaluator evaluator = new ContractEvaluator(new ContratosEnMemoria(List.of(vigente, vencido, suspendido)),
                new ReglasEnMemoria(reglas));

        List<ContractRule> resultado = evaluator.applicableRules(PARTNER, MANUFACTURER, sku, LocalDate.of(2026, 6, 1));

        assertThat(resultado).extracting(ContractRule::getId).containsExactly(
                UUID.fromString("00000000-0000-0000-0000-000000000009"),
                UUID.fromString("00000000-0000-0000-0000-000000000001"),
                UUID.fromString("00000000-0000-0000-0000-000000000002"),
                UUID.fromString("00000000-0000-0000-0000-000000000003"),
                UUID.fromString("00000000-0000-0000-0000-000000000004"),
                UUID.fromString("00000000-0000-0000-0000-0000000000a1"),
                UUID.fromString("00000000-0000-0000-0000-0000000000b2"));

        // Fuera de la vigencia del contrato vigente no hay ninguna regla.
        assertThat(evaluator.applicableRules(PARTNER, MANUFACTURER, sku, TO.plusDays(1))).isEmpty();
        // Un fabricante distinto no tiene reglas.
        assertThat(evaluator.applicableRules(PARTNER, UUID.randomUUID(), sku, LocalDate.of(2026, 6, 1))).isEmpty();
        // Sin SKU solo aplican las de ambito MANUFACTURER.
        assertThat(evaluator.applicableRules(PARTNER, MANUFACTURER, null, LocalDate.of(2026, 6, 1)))
                .extracting(ContractRule::getScope)
                .containsOnly(ContractRuleScope.MANUFACTURER);
    }

    private static ContractRule regla(Contract contrato, String id, ContractRuleType type, ContractRuleScope scope,
                                     UUID scopeRef, int priority) {
        return ContractRule.define(UUID.fromString(id), contrato.getTenantId(), contrato.getId(), type, scope, scopeRef,
                "{\"v\":1}", priority, false);
    }

    private static void setStatus(ContractCommitment commitment, CommitmentStatus status) {
        try {
            Field field = ContractCommitment.class.getDeclaredField("status");
            field.setAccessible(true);
            field.set(commitment, status);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(error);
        }
    }

    /** Doble en memoria del puerto de contratos para el evaluador. */
    private static final class ContratosEnMemoria implements ContractRepository {

        private final Map<UUID, Contract> contratos = new LinkedHashMap<>();

        ContratosEnMemoria(List<Contract> contratos) {
            contratos.forEach(contrato -> this.contratos.put(contrato.getId(), contrato));
        }

        @Override
        public Contract save(Contract contract) {
            contratos.put(contract.getId(), contract);
            return contract;
        }

        @Override
        public Optional<Contract> findById(UUID tenantId, UUID id) {
            return Optional.ofNullable(contratos.get(id)).filter(c -> c.getTenantId().equals(tenantId));
        }

        @Override
        public List<Contract> findByPartnerAndManufacturer(UUID partnerId, UUID manufacturerId) {
            return contratos.values().stream()
                    .filter(c -> c.getPartnerId().equals(partnerId) && c.getManufacturerId().equals(manufacturerId))
                    .toList();
        }

        @Override
        public List<Contract> findByPartner(UUID tenantId, UUID partnerId) {
            return contratos.values().stream()
                    .filter(c -> c.getTenantId().equals(tenantId) && c.getPartnerId().equals(partnerId))
                    .toList();
        }

        @Override
        public List<Contract> findAll(UUID tenantId) {
            return contratos.values().stream().filter(c -> c.getTenantId().equals(tenantId)).toList();
        }

        @Override
        public boolean existsByCode(UUID tenantId, String code) {
            return contratos.values().stream()
                    .anyMatch(c -> c.getTenantId().equals(tenantId) && c.getCode().equals(code));
        }

        @Override
        public List<Contract> findActiveDue(UUID tenantId, LocalDate today) {
            return contratos.values().stream()
                    .filter(c -> c.getTenantId().equals(tenantId) && c.getStatus() == ContractStatus.ACTIVE
                            && c.getValidTo().isBefore(today))
                    .toList();
        }
    }

    /** Doble en memoria del puerto de reglas para el evaluador. */
    private static final class ReglasEnMemoria implements ContractRuleRepository {

        private final List<ContractRule> reglas;

        ReglasEnMemoria(List<ContractRule> reglas) {
            this.reglas = new ArrayList<>(reglas);
        }

        @Override
        public ContractRule save(ContractRule rule) {
            reglas.add(rule);
            return rule;
        }

        @Override
        public List<ContractRule> findByContractId(UUID tenantId, UUID contractId) {
            return reglas.stream()
                    .filter(r -> r.getTenantId().equals(tenantId) && r.getContractId().equals(contractId))
                    .toList();
        }

        @Override
        public boolean existsByTypeAndPriority(UUID tenantId, UUID contractId, ContractRuleType ruleType, int priority) {
            return reglas.stream().anyMatch(r -> r.getTenantId().equals(tenantId) && r.getContractId().equals(contractId)
                    && r.getRuleType() == ruleType && r.getPriority() == priority);
        }
    }
}
