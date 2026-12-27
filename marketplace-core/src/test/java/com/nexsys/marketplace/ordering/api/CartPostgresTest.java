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
import com.nexsys.marketplace.ordering.app.CartResponse;
import com.nexsys.marketplace.ordering.app.CartService;
import com.nexsys.marketplace.ordering.app.CreateCartRequest;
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
 * WF-22 sobre PostgreSQL real: la linea del carrito referencia un PriceCalculation real, cantidad 0 es
 * 422/400 VALIDATION_FAILED, carrito de otro tenant es 404, carrito vencido rechaza addLine con 409
 * CART_EXPIRED, expire-carts emite CartExpired una sola vez, recalcular solo toca lineas con precio
 * vencido (calculo nuevo + repriced) y el PriceCalculation anterior queda intacto, quitar linea y RLS.
 */
class CartPostgresTest extends AbstractPostgresTest {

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
    void carrito_con_precio_real_recalculo_expiracion_y_rls() {
        UUID tenant = crearTenant();
        UUID otro = crearTenant();
        UUID actor = UUID.randomUUID();
        UUID sku;
        UUID partner;
        UUID cartId;
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenant)) {
            String s = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
            UUID manufacturer = manufacturers.register(new RegisterManufacturerRequest("MFR-" + s, "Fab " + s, "Marca",
                    "CO", "https://example.test", null), actor).id();
            partner = partners.register(new RegisterPartnerRequest("P-" + s, "Partner " + s, PartnerType.RESELLER,
                    "GOLD", new BigDecimal("1000000"), "COP", null, "CO", "ENTERPRISE", 30), actor).id();
            UUID catalogId = catalog.createCatalog(new CreateCatalogRequest("Cat " + s, "COP", null), actor).id();
            UUID categoryId = catalog.createCategory(catalogId, new CreateCategoryRequest("Portátiles", null), actor).id();
            UUID productId = products.createProduct(new CreateProductRequest(catalogId, manufacturer, categoryId,
                    ProductType.HARDWARE, "Portátil " + s, null), actor).id();
            sku = products.addSku(productId, new AddSkuRequest("NEX-" + s, "Laptop", "unit", "standard", null, null,
                    Map.of()), actor).id();
            publication.publish(productId, actor);
            UUID listId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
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
                        """, itemId, tenant, listId, sku);
            });

            CartResponse cart = carts.create(new CreateCartRequest(partner, null, "COP"), actor);
            cartId = cart.id();
            assertThat(cart.status()).isEqualTo("ACTIVE");
            assertThat(cart.expiresAt()).isNotBlank();

            CartResponse withLine = carts.addLine(cartId, new AddCartLineRequest(sku, 2, null), actor);
            assertThat(withLine.lines()).hasSize(1);
            assertThat(withLine.lines().get(0).priceCalculationId()).isNotNull();
            assertThat(withLine.lines().get(0).finalPrice()).isEqualTo("2000.00");
            assertThat(withLine.lines().get(0).unitPrice()).isEqualTo("1000.0000");
            assertThat(withLine.lines().get(0).status()).isEqualTo("OK");
            assertThat(withLine.lines().get(0).repriced()).isFalse();

            // Cantidad 0: VALIDATION_FAILED (422/400) antes de tocar el carrito.
            assertThatThrownBy(() -> carts.addLine(cartId, new AddCartLineRequest(sku, 0, null), actor))
                    .isInstanceOf(DomainException.class)
                    .satisfies(error -> assertThat(((DomainException) error).errorCode())
                            .isEqualTo(ErrorCode.VALIDATION_FAILED));

            // Recalculo con el precio vencido: calculo nuevo, linea repriced y el calculo anterior intacto.
            UUID oldCalculation = withLine.lines().get(0).priceCalculationId();
            ejecutar(tenant, () -> jdbc.update(
                    "update cart_line set price_valid_until = now() - interval '1 minute' where cart_id = ?", cartId));
            long calculationsBefore = numero(tenant, "select count(*) from price_calculation where sku_id = ?", sku);
            CartResponse recalculated = carts.recalculate(cartId, actor);
            UUID newCalculation = recalculated.lines().get(0).priceCalculationId();
            assertThat(newCalculation).isNotEqualTo(oldCalculation);
            assertThat(recalculated.lines().get(0).repriced()).isTrue();
            assertThat(recalculated.lines().get(0).status()).isEqualTo("OK");
            assertThat(numero(tenant, "select count(*) from price_calculation where sku_id = ?", sku))
                    .isEqualTo(calculationsBefore + 1);
            assertThat(texto(tenant, "select final_price::text from price_calculation where id = ?", oldCalculation))
                    .isEqualTo("2000.0000");

            // Quitar linea.
            UUID lineId = recalculated.lines().get(0).id();
            assertThat(carts.removeLine(cartId, lineId, actor).lines()).isEmpty();
            carts.addLine(cartId, new AddCartLineRequest(sku, 1, null), actor);

            // Carrito vencido: addLine 409 CART_EXPIRED; expire-carts lo marca EXPIRED y emite CartExpired una vez.
            ejecutar(tenant, () -> jdbc.update(
                    "update cart set expires_at = now() - interval '1 minute' where id = ?", cartId));
            assertThatThrownBy(() -> carts.addLine(cartId, new AddCartLineRequest(sku, 1, null), actor))
                    .isInstanceOf(DomainException.class)
                    .satisfies(error -> assertThat(((DomainException) error).errorCode()).isEqualTo(ErrorCode.CART_EXPIRED));
            assertThat(carts.expireDue(500)).isEqualTo(1);
            assertThat(carts.expireDue(500)).isZero();
            assertThat(texto(tenant, "select status from cart where id = ?", cartId)).isEqualTo("EXPIRED");
            assertThat(numero(tenant, "select count(*) from outbox_event where tenant_id = ? and event_type = 'CartExpired'",
                    tenant)).isEqualTo(1);
        }

        // RLS: otro tenant no ve el carrito (404 via servicio) ni sus filas.
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(otro)) {
            assertThatThrownBy(() -> carts.get(cartId))
                    .isInstanceOf(DomainException.class)
                    .satisfies(error -> assertThat(((DomainException) error).errorCode()).isEqualTo(ErrorCode.NOT_FOUND));
        }
        assertThat(numero(otro, "select count(*) from cart")).isZero();
        assertThat(numero(otro, "select count(*) from cart_line")).isZero();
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
        String code = "CRT-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return tenantService.create(new CreateTenantRequest(code, "Tenant CRT", TenantType.RESELLER, "COP",
                "America/Bogota")).id();
    }
}
