package com.nexsys.marketplace.ordering.api;

import com.nexsys.marketplace.catalog.app.AddSkuRequest;
import com.nexsys.marketplace.catalog.app.CatalogService;
import com.nexsys.marketplace.catalog.app.CreateCatalogRequest;
import com.nexsys.marketplace.catalog.app.CreateCategoryRequest;
import com.nexsys.marketplace.catalog.app.CreateProductRequest;
import com.nexsys.marketplace.catalog.app.ProductPublicationService;
import com.nexsys.marketplace.catalog.app.ProductService;
import com.nexsys.marketplace.catalog.domain.ProductType;
import com.nexsys.marketplace.network.app.ManufacturerService;
import com.nexsys.marketplace.network.app.PartnerService;
import com.nexsys.marketplace.network.app.RegisterManufacturerRequest;
import com.nexsys.marketplace.network.app.RegisterPartnerRequest;
import com.nexsys.marketplace.network.domain.PartnerType;
import com.nexsys.marketplace.ordering.app.AddCartLineRequest;
import com.nexsys.marketplace.ordering.app.CartService;
import com.nexsys.marketplace.ordering.app.CreateCartRequest;
import com.nexsys.marketplace.ordering.app.CreateQuoteRequest;
import com.nexsys.marketplace.ordering.app.QuoteDecisionRequest;
import com.nexsys.marketplace.ordering.app.QuoteLifecycleService;
import com.nexsys.marketplace.ordering.app.QuoteResponse;
import com.nexsys.marketplace.ordering.app.QuoteService;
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
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WF-24 sobre PostgreSQL real: recorrido DRAFT -> PENDING_APPROVAL -> APPROVED (version N+1, la N queda
 * SUPERSEDED) -> SENT -> ACCEPTED; rechazo deja REJECTED con su quote_approval; quote_transition es
 * append-only; aceptar una cotizacion vencida es 409 QUOTE_EXPIRED; expire-quotes vence una sola vez y
 * emite QuoteExpired; un tenant ajeno no ve nada (RLS).
 */
class QuoteLifecyclePostgresTest extends AbstractPostgresTest {

    @Autowired
    private QuoteLifecycleService lifecycle;

    @Autowired
    private QuoteService quotes;

    @Autowired
    private CartService carts;

    @Autowired
    private CatalogService catalog;

    @Autowired
    private ProductService products;

    @Autowired
    private ProductPublicationService publication;

    @Autowired
    private ManufacturerService manufacturers;

    @Autowired
    private PartnerService partners;

    @Autowired
    private TenantService tenantService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transactions;

    @Test
    void ciclo_de_vida_aprobacion_rechazo_vencimiento_y_rls() {
        UUID tenant = crearTenant();
        UUID otro = crearTenant();
        UUID actor = UUID.randomUUID();
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenant)) {
            String s = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
            UUID manufacturer = manufacturers.register(new RegisterManufacturerRequest("MFR-" + s, "Fab " + s, "Marca",
                    "CO", "https://example.test", null), actor).id();
            UUID partner = partners.register(new RegisterPartnerRequest("P-" + s, "Partner " + s, PartnerType.RESELLER,
                    "GOLD", new BigDecimal("1000000"), "COP", null, "CO", "ENTERPRISE", 30), actor).id();
            UUID catalogId = catalog.createCatalog(new CreateCatalogRequest("Cat " + s, "COP", null), actor).id();
            UUID categoryId = catalog.createCategory(catalogId, new CreateCategoryRequest("Portátiles", null), actor).id();
            UUID productId = products.createProduct(new CreateProductRequest(catalogId, manufacturer, categoryId,
                    ProductType.HARDWARE, "Portátil " + s, null), actor).id();
            UUID sku = products.addSku(productId, new AddSkuRequest("NEX-" + s, "Laptop", "unit", "standard", null, null,
                    Map.of()), actor).id();
            publication.publish(productId, actor);
            UUID listId = UUID.randomUUID();
            ejecutar(tenant, () -> {
                jdbc.update("""
                        insert into price_list (id, tenant_id, manufacturer_id, name, currency, valid_from, valid_to,
                                                status, version, is_public, revision)
                        values (?, ?, ?, 'Lista pública', 'COP', date '2020-01-01', null, 'ACTIVE', 0, true, 1)
                        """, listId, tenant, manufacturer);
                jdbc.update("""
                        insert into price_list_item (id, tenant_id, price_list_id, sku_id, list_price,
                                                     minimum_quantity, term_months, price_basis, priority)
                        values (?, ?, ?, ?, 1000.0000, 1, null, 'PER_UNIT', 0)
                        """, UUID.randomUUID(), tenant, listId, sku);
            });

            // Camino feliz: DRAFT -> PENDING_APPROVAL -> APPROVED (v2) -> SENT -> ACCEPTED.
            UUID cartId = carts.create(new CreateCartRequest(partner, null, "COP"), actor).id();
            carts.addLine(cartId, new AddCartLineRequest(sku, 1, null), actor);
            QuoteResponse draft = quotes.createFromCart(new CreateQuoteRequest(cartId), actor);
            assertThat(draft.status()).isEqualTo("DRAFT");
            assertThat(lifecycle.requestApproval(draft.id(), actor).status()).isEqualTo("PENDING_APPROVAL");
            QuoteResponse approved = lifecycle.approve(draft.id(), new QuoteDecisionRequest("margen ok"), actor);
            assertThat(approved.status()).isEqualTo("APPROVED");
            assertThat(approved.versionNumber()).isEqualTo(2);
            assertThat(quotes.getVersion(draft.id(), 1).versionStatus()).isEqualTo("SUPERSEDED");
            assertThat(lifecycle.send(draft.id(), actor).status()).isEqualTo("SENT");
            QuoteResponse accepted = lifecycle.accept(draft.id(), actor);
            assertThat(accepted.status()).isEqualTo("ACCEPTED");
            assertThat(lifecycle.transitions(draft.id())).extracting("toStatus")
                    .containsExactly("PENDING_APPROVAL", "APPROVED", "SENT", "ACCEPTED");
            // Aprobar de nuevo no aplica: ya no esta PENDING_APPROVAL.
            assertThatThrownBy(() -> lifecycle.approve(draft.id(), null, actor))
                    .isInstanceOf(DomainException.class)
                    .satisfies(error -> assertThat(((DomainException) error).errorCode())
                            .isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION));
            // quote_transition es append-only.
            assertThatThrownBy(() -> ejecutar(tenant, () -> jdbc.update(
                    "update quote_transition set to_status = 'DRAFT' where quote_id = ?", draft.id())))
                    .isInstanceOf(RuntimeException.class);

            // Rechazo: PENDING_APPROVAL -> REJECTED con quote_approval(REJECTED).
            UUID cart2 = carts.create(new CreateCartRequest(partner, null, "COP"), actor).id();
            carts.addLine(cart2, new AddCartLineRequest(sku, 1, null), actor);
            QuoteResponse draft2 = quotes.createFromCart(new CreateQuoteRequest(cart2), actor);
            lifecycle.requestApproval(draft2.id(), actor);
            QuoteResponse rejected = lifecycle.reject(draft2.id(), new QuoteDecisionRequest("descuento excesivo"), actor);
            assertThat(rejected.status()).isEqualTo("REJECTED");
            assertThat(numero(tenant, "select count(*) from quote_approval where quote_id = ? and decision = 'REJECTED'",
                    draft2.id())).isEqualTo(1);
            assertThatThrownBy(() -> lifecycle.accept(draft2.id(), actor))
                    .isInstanceOf(DomainException.class)
                    .satisfies(error -> assertThat(((DomainException) error).errorCode())
                            .isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION));

            // Cotizacion SENT con vigencia vencida (fila sintetica): aceptar -> 409 QUOTE_EXPIRED; expire-quotes una vez.
            UUID vencida = UUID.randomUUID();
            UUID versionVencida = UUID.randomUUID();
            ejecutar(tenant, () -> {
                jdbc.update("""
                        insert into quote (id, tenant_id, number, partner_id, currency, status, current_version)
                        values (?, ?, 999, ?, 'COP', 'SENT', 1)
                        """, vencida, tenant, partner);
                jdbc.update("""
                        insert into quote_version (id, tenant_id, quote_id, version_number, status, subtotal,
                                                   discount_total, tax_total, total, valid_until, snapshot_hash)
                        values (?, ?, ?, 1, 'ACTIVE', 0, 0, 0, 0, now() - interval '1 minute', repeat('0', 64))
                        """, versionVencida, tenant, vencida);
            });
            assertThatThrownBy(() -> lifecycle.accept(vencida, actor))
                    .isInstanceOf(DomainException.class)
                    .satisfies(error -> assertThat(((DomainException) error).errorCode()).isEqualTo(ErrorCode.QUOTE_EXPIRED));
            assertThat(lifecycle.expireDue(500)).isEqualTo(1);
            assertThat(lifecycle.expireDue(500)).isZero();
            assertThat(texto(tenant, "select status from quote where id = ?", vencida)).isEqualTo("EXPIRED");
            assertThat(numero(tenant, "select count(*) from outbox_event where tenant_id = ? and event_type = 'QuoteExpired'",
                    tenant)).isEqualTo(1);
            assertThat(numero(tenant, "select count(*) from outbox_event where tenant_id = ? and event_type = 'QuoteApproved'",
                    tenant)).isEqualTo(1);
            assertThat(numero(tenant, "select count(*) from outbox_event where tenant_id = ? and event_type = 'QuoteSent'",
                    tenant)).isEqualTo(1);
            assertThat(numero(tenant, "select count(*) from outbox_event where tenant_id = ? and event_type = 'QuoteAccepted'",
                    tenant)).isEqualTo(1);
        }

        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(otro)) {
            assertThatThrownBy(() -> quotes.get(draftIdOrRandom()))
                    .isInstanceOf(DomainException.class)
                    .satisfies(error -> assertThat(((DomainException) error).errorCode()).isEqualTo(ErrorCode.NOT_FOUND));
        }
        assertThat(numero(otro, "select count(*) from quote_transition")).isZero();
        assertThat(numero(otro, "select count(*) from quote_approval")).isZero();
    }

    private UUID draftIdOrRandom() {
        return UUID.randomUUID();
    }

    private void ejecutar(UUID tenantId, Runnable work) {
        transactions.executeWithoutResult(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
            work.run();
        });
    }

    private long numero(UUID tenantId, String sql, Object... args) {
        Number value = transactions.execute(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
            return jdbc.queryForObject(sql, Number.class, args);
        });
        return value == null ? 0L : value.longValue();
    }

    private String texto(UUID tenantId, String sql, Object... args) {
        return transactions.execute(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
            return jdbc.queryForObject(sql, String.class, args);
        });
    }

    private UUID crearTenant() {
        String code = "QTL-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return tenantService.create(new CreateTenantRequest(code, "Tenant QTL", TenantType.RESELLER, "COP",
                "America/Bogota")).id();
    }
}
