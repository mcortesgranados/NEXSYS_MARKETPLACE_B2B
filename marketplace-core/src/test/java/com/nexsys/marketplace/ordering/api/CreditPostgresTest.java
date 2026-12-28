package com.nexsys.marketplace.ordering.api;

import com.nexsys.marketplace.network.app.PartnerService;
import com.nexsys.marketplace.network.app.RegisterPartnerRequest;
import com.nexsys.marketplace.network.domain.PartnerType;
import com.nexsys.marketplace.ordering.app.CancelOrderRequest;
import com.nexsys.marketplace.ordering.app.ConfirmOrderRequest;
import com.nexsys.marketplace.ordering.app.CreateOrderRequest;
import com.nexsys.marketplace.ordering.app.CreditAccountRequest;
import com.nexsys.marketplace.ordering.app.CreditAccountResponse;
import com.nexsys.marketplace.ordering.app.CreditService;
import com.nexsys.marketplace.ordering.app.OrderLineRequest;
import com.nexsys.marketplace.ordering.app.OrderResponse;
import com.nexsys.marketplace.ordering.app.OrderService;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import com.nexsys.marketplace.support.AbstractPostgresTest;
import com.nexsys.marketplace.tenancy.app.CreateTenantRequest;
import com.nexsys.marketplace.tenancy.app.TenantService;
import com.nexsys.marketplace.tenancy.domain.TenantType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WF-27 sobre PostgreSQL real (P-17): dos ordenes concurrentes por el ultimo cupo dejan una confirmada
 * y la otra con 409 CREDIT_LIMIT_EXCEEDED; el libro queda cuadrado tras reservar, consumir, pagar y
 * liberar; la vista {@code credit_exposure} expone el disponible; cancelar devuelve el cupo; y RLS
 * aísla las lineas por tenant.
 */
class CreditPostgresTest extends AbstractPostgresTest {

    @Autowired
    private CreditService creditService;

    @Autowired
    private OrderService orderService;

    @Autowired
    private PartnerService partners;

    @Autowired
    private TenantService tenantService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transactions;

    @Test
    void dos_ordenes_por_el_ultimo_cupo_una_gana_y_la_otra_es_409_y_el_libro_cuadra() throws Exception {
        UUID tenant = crearTenant();
        UUID actor = UUID.randomUUID();
        UUID partner = registrarPartner(tenant, actor);
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenant)) {
            // Cupo exacto para UNA orden (7.990.000): la segunda concurrente debe perder.
            creditService.openOrChangeLimit(partner, new CreditAccountRequest("COP", new BigDecimal("7990000")));
            UUID orderA = crearOrden(tenant, partner, actor);
            UUID orderB = crearOrden(tenant, partner, actor);

            CyclicBarrier barrier = new CyclicBarrier(2);
            ExecutorService pool = Executors.newFixedThreadPool(2);
            Future<String> f1 = pool.submit(() -> {
                try (TenantContextHolder.Scope scope = TenantContextHolder.open(tenant)) {
                    barrier.await();
                    return orderService.confirm(orderA, new ConfirmOrderRequest(true, "cupo"), actor).status();
                } catch (DomainException denied) {
                    return denied.errorCode().name();
                }
            });
            Future<String> f2 = pool.submit(() -> {
                try (TenantContextHolder.Scope scope = TenantContextHolder.open(tenant)) {
                    barrier.await();
                    return orderService.confirm(orderB, new ConfirmOrderRequest(true, "cupo"), actor).status();
                } catch (DomainException denied) {
                    return denied.errorCode().name();
                }
            });
            List<String> outcomes = List.of(f1.get(), f2.get());
            pool.shutdownNow();
            assertThat(outcomes).containsExactlyInAnyOrder("CONFIRMED", "CREDIT_LIMIT_EXCEEDED");

            // El libro quedo con una sola reserva y disponible cero.
            assertThat(accountValue(tenant, partner, "reserved_amount")).isEqualByComparingTo("7990000");
            assertThat(exposure(tenant, partner, "available_amount")).isEqualByComparingTo("0");

            // Cancelar la orden confirmada devuelve el cupo y confirma la otra.
            UUID confirmed = "CONFIRMED".equals(outcomes.get(0)) ? orderA : orderB;
            OrderResponse cancelled = orderService.cancel(confirmed, new CancelOrderRequest("el cliente desiste"), actor);
            assertThat(cancelled.status()).isEqualTo("CANCELLED");
            assertThat(accountValue(tenant, partner, "reserved_amount")).isEqualByComparingTo("0");
            assertThat(exposure(tenant, partner, "available_amount")).isEqualByComparingTo("7990000");

            // Reservar -> consumir (factura) -> pagar: el libro queda cuadrado.
            creditService.reserve(tenant, partner, new BigDecimal("5000000"), "COP");
            creditService.consume(tenant, partner, new BigDecimal("5000000"), "COP");
            assertThat(accountValue(tenant, partner, "reserved_amount")).isEqualByComparingTo("0");
            assertThat(accountValue(tenant, partner, "consumed_amount")).isEqualByComparingTo("5000000");
            assertThat(exposure(tenant, partner, "available_amount")).isEqualByComparingTo("2990000");
            assertThatThrownBy(() -> creditService.reserve(tenant, partner, new BigDecimal("2990000.0001"), "COP"))
                    .isInstanceOf(DomainException.class)
                    .satisfies(error -> assertThat(((DomainException) error).errorCode())
                            .isEqualTo(ErrorCode.CREDIT_LIMIT_EXCEEDED));
            creditService.applyPayment(tenant, partner, new BigDecimal("5000000"), "COP");
            assertThat(accountValue(tenant, partner, "consumed_amount")).isEqualByComparingTo("0");
            assertThat(creditService.reconcile(tenant)).isEqualTo(1);
        }

        // Otro tenant no ve la linea (RLS + filtro por tenant).
        UUID otro = crearTenant();
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(otro)) {
            assertThat(creditService.list(partner)).isEmpty();
            assertThat(creditService.reconcile(otro)).isZero();
        }
    }

    private UUID crearOrden(UUID tenant, UUID partner, UUID actor) {
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenant)) {
            return orderService.create(new CreateOrderRequest(partner, null, null, null, null, "COP",
                            List.of(new OrderLineRequest(UUID.randomUUID(), 2, new BigDecimal("4250000"),
                                    new BigDecimal("510000"), BigDecimal.ZERO, 12))),
                    UUID.randomUUID().toString(), actor).id();
        }
    }

    private UUID registrarPartner(UUID tenant, UUID actor) {
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenant)) {
            String s = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
            return partners.register(new RegisterPartnerRequest("CP-" + s, "Partner " + s, PartnerType.RESELLER,
                    "GOLD", new BigDecimal("1000000"), "COP", null, "CO", "ENTERPRISE", 30), actor).id();
        }
    }

    private BigDecimal accountValue(UUID tenantId, UUID partnerId, String column) {
        return transactions.execute(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
            return jdbc.queryForObject("select " + column + " from credit_account where partner_id = ?", BigDecimal.class,
                    partnerId);
        });
    }

    private BigDecimal exposure(UUID tenantId, UUID partnerId, String column) {
        return transactions.execute(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
            return jdbc.queryForObject("select " + column + " from credit_exposure where partner_id = ?", BigDecimal.class,
                    partnerId);
        });
    }

    private UUID crearTenant() {
        String code = "CRD-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return tenantService.create(new CreateTenantRequest(code, "Tenant CRD", TenantType.RESELLER, "COP",
                "America/Bogota")).id();
    }
}
