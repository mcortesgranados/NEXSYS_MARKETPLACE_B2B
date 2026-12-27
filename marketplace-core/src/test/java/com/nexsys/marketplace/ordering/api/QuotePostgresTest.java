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
import com.nexsys.marketplace.ordering.app.QuoteResponse;
import com.nexsys.marketplace.ordering.app.QuoteService;
import com.nexsys.marketplace.ordering.app.QuoteVersionRequest;
import com.nexsys.marketplace.ordering.domain.QuoteLine;
import com.nexsys.marketplace.ordering.domain.QuoteLineRepository;
import com.nexsys.marketplace.ordering.domain.QuoteSnapshot;
import com.nexsys.marketplace.ordering.domain.QuoteTotals;
import com.nexsys.marketplace.ordering.domain.QuoteVersion;
import com.nexsys.marketplace.ordering.domain.QuoteVersionRepository;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WF-23 sobre PostgreSQL real: crear cotizacion desde carrito congela la version 1 y marca el carrito
 * CONVERTED; el snapshotHash se reproduce desde las filas guardadas; cambiar cantidad crea la v2 y deja
 * la v1 SUPERSEDED con totales y hash intactos; el trigger impide UPDATE/DELETE de importes en
 * quote_version; linea con precio vencido al versionar es 409 PRICE_EXPIRED; otro tenant no la ve; RLS.
 */
class QuotePostgresTest extends AbstractPostgresTest {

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
    private QuoteVersionRepository versions;

    @Autowired
    private QuoteLineRepository lines;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transactions;

    @Test
    void cotizacion_versionada_inmutable_reproducible_y_rls() {
        UUID tenant = crearTenant();
        UUID otro = crearTenant();
        UUID actor = UUID.randomUUID();
        UUID quoteId;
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

            UUID cartId = carts.create(new CreateCartRequest(partner, null, "COP"), actor).id();
            carts.addLine(cartId, new AddCartLineRequest(sku, 2, null), actor);

            QuoteResponse v1 = quotes.createFromCart(new CreateQuoteRequest(cartId), actor);
            quoteId = v1.id();
            assertThat(v1.number()).isEqualTo(1);
            assertThat(v1.versionNumber()).isEqualTo(1);
            assertThat(v1.total()).isEqualTo("2000.0000");
            assertThat(v1.lines()).hasSize(1);
            assertThat(v1.snapshotHash()).hasSize(64);
            assertThat(texto(tenant, "select status from cart where id = ?", cartId)).isEqualTo("CONVERTED");

            // El hash se reproduce desde la base: lineas + totales + moneda + vigencia guardados.
            Object[] leido = transactions.execute(status -> {
                jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenant.toString());
                QuoteVersion v = versions.findById(v1.versionId()).orElseThrow();
                return new Object[]{v, lines.findByTenantIdAndQuoteVersionId(tenant, v.getId())};
            });
            QuoteVersion stored = (QuoteVersion) leido[0];
            @SuppressWarnings("unchecked")
            List<QuoteLine> storedLines = (List<QuoteLine>) leido[1];
            assertThat(storedLines).as("lineas guardadas de la version 1").hasSize(1);
            QuoteTotals totals = new QuoteTotals(stored.getSubtotal(), stored.getDiscountTotal(), stored.getTaxTotal(),
                    stored.getTotal());
            assertThat(QuoteSnapshot.hash(v1.currency(), totals, stored.getValidUntil(), storedLines))
                    .isEqualTo(v1.snapshotHash());
            // Carrito ya convertido: no se reutiliza.
            assertThatThrownBy(() -> quotes.createFromCart(new CreateQuoteRequest(cartId), actor))
                    .isInstanceOf(DomainException.class)
                    .satisfies(error -> assertThat(((DomainException) error).errorCode())
                            .isEqualTo(ErrorCode.ILLEGAL_STATE_TRANSITION));

            // Cambiar cantidad: v2 con total nuevo; la v1 queda SUPERSEDED con total y hash intactos.
            QuoteResponse v2 = quotes.newVersion(quoteId,
                    new QuoteVersionRequest(List.of(new QuoteVersionRequest.Line(sku, 5, null))), actor);
            assertThat(v2.versionNumber()).isEqualTo(2);
            assertThat(v2.currentVersion()).isEqualTo(2);
            assertThat(v2.total()).isEqualTo("5000.0000");
            assertThat(v2.snapshotHash()).isNotEqualTo(v1.snapshotHash());
            QuoteResponse v1Again = quotes.getVersion(quoteId, 1);
            assertThat(v1Again.versionStatus()).isEqualTo("SUPERSEDED");
            assertThat(v1Again.total()).isEqualTo("2000.0000");
            assertThat(v1Again.snapshotHash()).isEqualTo(v1.snapshotHash());
            assertThat(quotes.get(quoteId).versionNumber()).isEqualTo(2);

            // La version es inmutable en la base: no se puede cambiar el total ni borrarla.
            assertThatThrownBy(() -> ejecutar(tenant, () -> jdbc.update(
                    "update quote_version set total = 1 where id = ?", v1.versionId())))
                    .isInstanceOf(RuntimeException.class);
            assertThatThrownBy(() -> ejecutar(tenant, () -> jdbc.update(
                    "delete from quote_version where id = ?", v1.versionId())))
                    .isInstanceOf(RuntimeException.class);

            // Linea con precio vencido al crear una version nueva: 409 PRICE_EXPIRED.
            ejecutar(tenant, () -> jdbc.update(
                    "update quote_line set price_valid_until = now() - interval '1 minute' where quote_version_id = ?",
                    v2.versionId()));
            assertThatThrownBy(() -> quotes.newVersion(quoteId, null, actor))
                    .isInstanceOf(DomainException.class)
                    .satisfies(error -> assertThat(((DomainException) error).errorCode())
                            .isEqualTo(ErrorCode.PRICE_EXPIRED));

            assertThat(numero(tenant, "select count(*) from outbox_event where tenant_id = ? and event_type = 'QuoteCreated'",
                    tenant)).isEqualTo(1);
            assertThat(numero(tenant, "select count(*) from outbox_event where tenant_id = ? and event_type = 'QuoteVersioned'",
                    tenant)).isEqualTo(1);
        }

        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(otro)) {
            assertThatThrownBy(() -> quotes.get(quoteId))
                    .isInstanceOf(DomainException.class)
                    .satisfies(error -> assertThat(((DomainException) error).errorCode()).isEqualTo(ErrorCode.NOT_FOUND));
        }
        assertThat(numero(otro, "select count(*) from quote")).isZero();
        assertThat(numero(otro, "select count(*) from quote_line")).isZero();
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
        String code = "QUO-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return tenantService.create(new CreateTenantRequest(code, "Tenant QUO", TenantType.RESELLER, "COP",
                "America/Bogota")).id();
    }
}
