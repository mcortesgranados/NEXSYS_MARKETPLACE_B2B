package com.nexsys.marketplace.network.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.network.app.AddContractRuleRequest;
import com.nexsys.marketplace.network.app.ApplicableRuleResponse;
import com.nexsys.marketplace.network.app.ContractService;
import com.nexsys.marketplace.network.app.ManufacturerService;
import com.nexsys.marketplace.network.app.OpenCommitmentRequest;
import com.nexsys.marketplace.network.app.PartnerService;
import com.nexsys.marketplace.network.app.RegisterManufacturerRequest;
import com.nexsys.marketplace.network.app.RegisterPartnerRequest;
import com.nexsys.marketplace.network.app.SignContractRequest;
import com.nexsys.marketplace.network.domain.ContractRuleScope;
import com.nexsys.marketplace.network.domain.ContractRuleType;
import com.nexsys.marketplace.network.domain.ContractType;
import com.nexsys.marketplace.network.domain.PartnerType;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import com.nexsys.marketplace.support.AbstractPostgresTest;
import com.nexsys.marketplace.tenancy.app.CreateTenantRequest;
import com.nexsys.marketplace.tenancy.app.TenantService;
import com.nexsys.marketplace.tenancy.domain.TenantType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WF-08 sobre PostgreSQL real: la RLS de {@code contract}, {@code contract_rule} y {@code contract_commitment}
 * aisla a los tenants, la escritura cruzada se rechaza y el {@code ContractEvaluator} solo ve los contratos
 * del tenant en contexto (el partner de otro tenant es {@code NOT_FOUND}).
 */
class ContractPostgresTest extends AbstractPostgresTest {

    private static final UUID SKU = UUID.fromString("22222222-2222-2222-2222-222222222222");

    @Autowired
    private ContractService contractService;

    @Autowired
    private PartnerService partnerService;

    @Autowired
    private ManufacturerService manufacturerService;

    @Autowired
    private TenantService tenantService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transactions;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void rls_aisla_contratos_reglas_y_compromisos_y_rechaza_escritura_cruzada() throws Exception {
        UUID a = crearTenant("CON");
        UUID b = crearTenant("CON");
        UUID actor = UUID.randomUUID();
        String manufacturerCode = "MFR-" + sufijo();
        UUID partnerA;
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(a)) {
            partnerA = partnerService.register(new RegisterPartnerRequest(
                    "CON-A-" + sufijo(), "Partner A S.A.S.", PartnerType.RESELLER, "GOLD", new BigDecimal("2000000"),
                    "COP", null, "CO", "ENTERPRISE", 30), actor).id();
            UUID manufacturerId = manufacturerService.register(new RegisterManufacturerRequest(
                    manufacturerCode, "Fabricante Contratos", "Marca", "CO", "https://example.test", null), actor).id();
            UUID contractId = contractService.sign(new SignContractRequest(partnerA, manufacturerId, "CTR-" + sufijo(),
                    ContractType.FRAMEWORK, "COP", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31), 30,
                    new BigDecimal("5000000"), false), actor).id();
            contractService.addRule(contractId, new AddContractRuleRequest(ContractRuleType.DISCOUNT,
                    ContractRuleScope.MANUFACTURER, null, json.readTree("{\"percent\":10}"), 100, true), actor);
            contractService.openCommitment(contractId, new OpenCommitmentRequest(LocalDate.of(2026, 1, 1),
                    LocalDate.of(2026, 3, 31), 10, new BigDecimal("1000"), "COP"), actor);
            contractService.activate(contractId, actor);
        }

        assertThat(contar(a, "select count(*) from contract where tenant_id = ?", a)).isEqualTo(1);
        assertThat(contar(a, "select count(*) from contract_rule where tenant_id = ?", a)).isEqualTo(1);
        assertThat(contar(a, "select count(*) from contract_commitment where tenant_id = ?", a)).isEqualTo(1);

        assertThat(contar(b, "select count(*) from contract where tenant_id = ?", a)).isZero();
        assertThat(contar(b, "select count(*) from contract_rule where tenant_id = ?", a)).isZero();
        assertThat(contar(b, "select count(*) from contract_commitment where tenant_id = ?", a)).isZero();

        // Escritura cruzada: con app.tenant_id = b no se puede insertar un contrato de a (WITH CHECK de RLS).
        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, b.toString());
            jdbc.update("""
                    insert into contract (id, tenant_id, partner_id, manufacturer_id, code, type, status, currency,
                                          valid_from, valid_to)
                    values (?, ?, ?, ?, ?, 'FRAMEWORK', 'DRAFT', 'COP', '2026-01-01', '2026-12-31')
                    """, UUID.randomUUID(), a, partnerA, UUID.randomUUID(), "X-" + sufijo());
        })).isInstanceOf(DataAccessException.class);
    }

    @Test
    void el_evaluador_solo_ve_contratos_del_tenant_en_contexto() throws Exception {
        UUID a = crearTenant("CON");
        UUID b = crearTenant("CON");
        UUID actor = UUID.randomUUID();
        UUID partnerA;
        UUID manufacturerId;
        UUID sku = UUID.randomUUID();
        List<ApplicableRuleResponse> rules;
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(a)) {
            partnerA = partnerService.register(new RegisterPartnerRequest(
                    "CON-E-" + sufijo(), "Partner E S.A.S.", PartnerType.RESELLER, "GOLD", new BigDecimal("1000000"),
                    "COP", null, "CO", "ENTERPRISE", 30), actor).id();
            manufacturerId = manufacturerService.register(new RegisterManufacturerRequest(
                    "MFR-E-" + sufijo(), "Fabricante Evaluador", null, "CO", null, null), actor).id();
            UUID contractId = contractService.sign(new SignContractRequest(partnerA, manufacturerId, "CTR-E-" + sufijo(),
                    ContractType.FRAMEWORK, "COP", LocalDate.of(2026, 1, 1), LocalDate.of(2027, 12, 31), 30,
                    BigDecimal.ZERO, false), actor).id();
            contractService.addRule(contractId, new AddContractRuleRequest(ContractRuleType.DISCOUNT,
                    ContractRuleScope.SKU, sku, json.readTree("{\"percent\":12}"), 10, true), actor);
            contractService.addRule(contractId, new AddContractRuleRequest(ContractRuleType.PAYMENT_TERM,
                    ContractRuleScope.MANUFACTURER, null, json.readTree("{\"days\":30}"), 10, false), actor);
            contractService.activate(contractId, actor);
            rules = contractService.applicableRules(partnerA, manufacturerId, sku, LocalDate.of(2026, 6, 1));
        }

        // Orden: misma prioridad, primero la de SKU (especificidad 4) y luego la de fabricante (1).
        assertThat(rules).extracting(ApplicableRuleResponse::scope).containsExactly("SKU", "MANUFACTURER");
        assertThat(rules).extracting(ApplicableRuleResponse::specificity).containsExactly(4, 1);

        // En otro tenant el partner de A no existe (RLS): NOT_FOUND.
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(b)) {
            assertThatThrownBy(() -> contractService.applicableRules(partnerA, manufacturerId, sku, LocalDate.of(2026, 6, 1)))
                    .isInstanceOf(DomainException.class)
                    .hasMessageContaining("Partner no encontrado");
            assertThat(contractService.list(null)).isEmpty();
        }
    }

    private static String sufijo() {
        return UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }

    private UUID crearTenant(String prefix) {
        String code = prefix + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return tenantService.create(new CreateTenantRequest(
                code, "Tenant " + prefix, TenantType.RESELLER, "COP", "America/Bogota")).id();
    }

    private int contar(UUID tenantId, String sql, Object... args) {
        Integer count = transactions.execute(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
            return jdbc.queryForObject(sql, Integer.class, args);
        });
        return count == null ? 0 : count;
    }
}
