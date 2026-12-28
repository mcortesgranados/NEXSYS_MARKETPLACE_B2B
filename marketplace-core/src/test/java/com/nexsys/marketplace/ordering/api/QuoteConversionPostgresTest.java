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
import com.nexsys.marketplace.ordering.app.OrderResponse;
import com.nexsys.marketplace.ordering.app.QuoteConversionService;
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
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WF-25 sobre PostgreSQL real: la conversion conserva los totales de la version (cambiar la lista
 * despues de aceptar no altera la orden), deja la cotizacion CONVERTED con su transicion y tres eventos
 * en el outbox, no admite segunda conversion (409), exige ACCEPTED y vigencia abierta, aisla por tenant
 * y con dos hilos sobre la misma version el indice unico parcial deja una sola orden.
 */
class QuoteConversionPostgresTest extends AbstractPostgresTest {

    @Autowired
    private QuoteConversionService conversion;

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
    void convertir_congela_totales_marca_convertida_y_no_admite_segunda_orden() {
        UUID tenant = crearTenant();
        UUID otro = crearTenant();
        UUID actor = UUID.randomUUID();
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenant)) {
            Escenario s = escenario(tenant, actor);
            QuoteResponse quote = aceptada(s, actor);
            // Sube la lista despues de aceptar: la orden debe conservar el precio de la version aceptada.
            ejecutar(tenant, () -> jdbc.update("update price_list_item set list_price = 99999.0000 where tenant_id = ?",
                    tenant));

            OrderResponse order = conversion.convert(quote.id(), 2, "conv-" + UUID.randomUUID(), actor);

            assertThat(order.status()).isEqualTo("PENDING_VALIDATION");
            assertThat(order.quoteId()).isEqualTo(quote.id());
            assertThat(order.quoteVersionId()).isNotNull();
            assertThat(order.total()).isEqualByComparingTo(new BigDecimal("2000"));
            assertThat(order.subtotal()).isEqualByComparingTo(new BigDecimal("2000"));
            assertThat(order.lines()).hasSize(1);
            assertThat(order.lines().get(0).unitPrice()).isEqualByComparingTo(new BigDecimal("1000"));
            assertThat(quotes.get(quote.id()).status()).isEqualTo("CONVERTED");
            assertThat(lifecycle.transitions(quote.id())).extracting("toStatus")
                    .containsExactly("PENDING_APPROVAL", "APPROVED", "SENT", "ACCEPTED", "CONVERTED");
            assertThat(numero(tenant, "select count(*) from outbox_event where aggregate_id = ? and event_type = 'QuoteConverted'",
                    quote.id())).isEqualTo(1);
            assertThat(numero(tenant, "select count(*) from outbox_event where aggregate_id = ? and event_type = 'OrderDraftCreated'",
                    order.id())).isEqualTo(1);
            assertThat(numero(tenant, "select count(*) from outbox_event where aggregate_id = ? and event_type = 'OrderPlaced'",
                    order.id())).isEqualTo(1);
            // quote_version_id quedo persistido en la orden.
            assertThat(texto(tenant, "select quote_version_id::text from sales_order where id = ?", order.id()))
                    .isEqualTo(order.quoteVersionId().toString());

            // Segunda conversion con otra clave: 409 y una sola orden.
            assertThatThrownBy(() -> conversion.convert(quote.id(), 2, "conv-" + UUID.randomUUID(), actor))
                    .isInstanceOf(DomainException.class)
                    .satisfies(error -> assertThat(((DomainException) error).errorCode())
                            .isEqualTo(ErrorCode.QUOTE_ALREADY_CONVERTED));
            assertThat(numero(tenant, "select count(*) from sales_order where quote_id = ?", quote.id())).isEqualTo(1);
        }

        // Otro tenant no ve la cotizacion ni la orden (RLS) y no puede convertirla.
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(otro)) {
            assertThatThrownBy(() -> conversion.convert(UUID.randomUUID(), 2, "conv-otro", UUID.randomUUID()))
                    .isInstanceOf(DomainException.class)
                    .satisfies(error -> assertThat(((DomainException) error).errorCode()).isEqualTo(ErrorCode.NOT_FOUND));
            assertThat(numero(otro, "select count(*) from sales_order")).isZero();
        }
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenant)) {
            assertThat(numero(tenant, "select count(*) from sales_order where tenant_id = ?", otro)).isZero();
        }
    }

    @Test
    void version_no_aceptada_es_409_y_dos_hilos_dejan_una_sola_orden() throws Exception {
        UUID tenant = crearTenant();
        UUID actor = UUID.randomUUID();
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenant)) {
            Escenario s = escenario(tenant, actor);

            // La cotizacion todavia en DRAFT: 409 QUOTE_NOT_ACCEPTED.
            UUID cart = carts.create(new CreateCartRequest(s.partnerId(), null, "COP"), actor).id();
            carts.addLine(cart, new AddCartLineRequest(s.skuId(), 1, null), actor);
            QuoteResponse draft = quotes.createFromCart(new CreateQuoteRequest(cart), actor);
            assertThatThrownBy(() -> conversion.convert(draft.id(), 1, "conv-" + UUID.randomUUID(), actor))
                    .isInstanceOf(DomainException.class)
                    .satisfies(error -> assertThat(((DomainException) error).errorCode())
                            .isEqualTo(ErrorCode.QUOTE_NOT_ACCEPTED));

            // Dos hilos convierten la misma version aceptada a la vez: el indice unico parcial deja una orden.
            QuoteResponse accepted = aceptada(s, actor);
            CyclicBarrier barrier = new CyclicBarrier(2);
            ExecutorService pool = Executors.newFixedThreadPool(2);
            Callable<String> task = () -> {
                try (TenantContextHolder.Scope scope = TenantContextHolder.open(tenant)) {
                    barrier.await();
                    return conversion.convert(accepted.id(), accepted.versionNumber(), "race-" + UUID.randomUUID(), actor).id().toString();
                } catch (DomainException expected) {
                    return expected.errorCode().name();
                }
            };
            List<Future<String>> futures = List.of(pool.submit(task), pool.submit(task));
            String a = futures.get(0).get();
            String b = futures.get(1).get();
            pool.shutdownNow();
            assertThat(List.of(a, b)).containsOnlyOnce("QUOTE_ALREADY_CONVERTED");
            assertThat(numero(tenant, "select count(*) from sales_order where quote_id = ?", accepted.id())).isEqualTo(1);
        }
    }

    private record Escenario(UUID partnerId, UUID skuId) {
    }

    private Escenario escenario(UUID tenant, UUID actor) {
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
        return new Escenario(partner, sku);
    }

    /** Crea carrito, agrega la linea y recorre el ciclo hasta ACCEPTED (version 2). */
    private QuoteResponse aceptada(Escenario s, UUID actor) {
        UUID cart = carts.create(new CreateCartRequest(s.partnerId(), null, "COP"), actor).id();
        carts.addLine(cart, new AddCartLineRequest(s.skuId(), 2, null), actor);
        QuoteResponse draft = quotes.createFromCart(new CreateQuoteRequest(cart), actor);
        lifecycle.requestApproval(draft.id(), actor);
        lifecycle.approve(draft.id(), new QuoteDecisionRequest("margen ok"), actor);
        lifecycle.send(draft.id(), actor);
        return lifecycle.accept(draft.id(), actor);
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
        String code = "QCV-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return tenantService.create(new CreateTenantRequest(code, "Tenant QCV", TenantType.RESELLER, "COP",
                "America/Bogota")).id();
    }
}
