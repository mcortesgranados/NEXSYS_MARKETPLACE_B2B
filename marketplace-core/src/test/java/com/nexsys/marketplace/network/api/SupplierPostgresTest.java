package com.nexsys.marketplace.network.api;

import com.nexsys.marketplace.network.app.AddSupplierProductRequest;
import com.nexsys.marketplace.network.app.CreateSupplierPurchaseOrderRequest;
import com.nexsys.marketplace.network.app.RegisterSupplierRequest;
import com.nexsys.marketplace.network.app.SupplierCatalogService;
import com.nexsys.marketplace.network.domain.SupplierType;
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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WF-06 sobre PostgreSQL real: la RLS de {@code supplier}, {@code supplier_product} y
 * {@code supplier_purchase_order} aisla a los tenants (B no ve lo de A y la escritura cruzada se rechaza).
 */
class SupplierPostgresTest extends AbstractPostgresTest {

    @Autowired
    private SupplierCatalogService supplierCatalogService;

    @Autowired
    private TenantService tenantService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transactions;

    @Test
    void rls_aisla_proveedores_productos_y_ordenes_entre_tenants() {
        UUID a = crearTenant("SUP");
        UUID b = crearTenant("SUP");
        UUID actor = UUID.randomUUID();

        UUID supplierId;
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(a)) {
            supplierId = supplierCatalogService.register(new RegisterSupplierRequest(
                    "SUP-PG-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase(), "Proveedor PG S.A.S.",
                    SupplierType.DISTRIBUTOR, "CO", "900111222"), actor).id();
            supplierCatalogService.addProduct(supplierId, new AddSupplierProductRequest("SKU-PG-1", "Producto PG",
                    new BigDecimal("150.0000"), "USD", 5, 2), actor);
            supplierCatalogService.createPurchaseOrder(supplierId, new CreateSupplierPurchaseOrderRequest(
                    null, "USD", new BigDecimal("1500.0000"), null, "PG-1"), actor);
        }

        assertThat(contar(a, "select count(*) from supplier where tenant_id = ?", a)).isEqualTo(1);
        assertThat(contar(a, "select count(*) from supplier_product where tenant_id = ?", a)).isEqualTo(1);
        assertThat(contar(a, "select count(*) from supplier_purchase_order where tenant_id = ?", a)).isEqualTo(1);

        assertThat(contar(b, "select count(*) from supplier where tenant_id = ?", a)).isZero();
        assertThat(contar(b, "select count(*) from supplier_product where tenant_id = ?", a)).isZero();
        assertThat(contar(b, "select count(*) from supplier_purchase_order where tenant_id = ?", a)).isZero();

        // Escritura cruzada: el WITH CHECK de la politica RLS la rechaza.
        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, b.toString());
            jdbc.update("""
                    insert into supplier (id, tenant_id, code, legal_name, type, status)
                    values (?, ?, 'X', 'Cruzado', 'DISTRIBUTOR', 'ACTIVE')
                    """, UUID.randomUUID(), a);
        })).isInstanceOf(DataAccessException.class);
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
