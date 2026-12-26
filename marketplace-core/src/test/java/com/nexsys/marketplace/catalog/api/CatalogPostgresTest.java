package com.nexsys.marketplace.catalog.api;

import com.nexsys.marketplace.catalog.app.CatalogService;
import com.nexsys.marketplace.catalog.app.CreateCatalogRequest;
import com.nexsys.marketplace.catalog.app.CreateCategoryRequest;
import com.nexsys.marketplace.catalog.app.DefineAttributeRequest;
import com.nexsys.marketplace.catalog.app.MoveCategoryRequest;
import com.nexsys.marketplace.catalog.domain.AttributeType;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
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

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WF-09 sobre PostgreSQL real: la RLS de {@code catalog}, {@code category} y {@code product_attribute}
 * aisla a los tenants, la escritura cruzada se rechaza, y el repath del subarbol (JPQL sobre
 * {@code substring} y {@code concat}) funciona en PostgreSQL al mover una categoria.
 */
class CatalogPostgresTest extends AbstractPostgresTest {

    @Autowired
    private CatalogService catalogService;

    @Autowired
    private TenantService tenantService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transactions;

    @Test
    void rls_aisla_catalogo_categoria_y_atributo_y_rechaza_escritura_cruzada() {
        UUID a = crearTenant("CAT");
        UUID b = crearTenant("CAT");
        UUID actor = UUID.randomUUID();
        UUID catalogA;
        UUID categoryA;
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(a)) {
            catalogA = catalogService.createCatalog(new CreateCatalogRequest("Catálogo A", "COP", null), actor).id();
            categoryA = catalogService.createCategory(catalogA, new CreateCategoryRequest("Portátiles", null), actor).id();
            catalogService.defineAttribute(new DefineAttributeRequest(catalogA, "ram_gb", "Memoria RAM",
                    AttributeType.NUMBER, "GB", true), actor);
        }

        assertThat(contar(a, "select count(*) from catalog where tenant_id = ?", a)).isEqualTo(1);
        assertThat(contar(a, "select count(*) from category where tenant_id = ?", a)).isEqualTo(1);
        assertThat(contar(a, "select count(*) from product_attribute where tenant_id = ?", a)).isEqualTo(1);

        assertThat(contar(b, "select count(*) from catalog where tenant_id = ?", a)).isZero();
        assertThat(contar(b, "select count(*) from category where tenant_id = ?", a)).isZero();
        assertThat(contar(b, "select count(*) from product_attribute where tenant_id = ?", a)).isZero();

        // Escritura cruzada: con app.tenant_id = b no se puede insertar una categoria de a.
        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, b.toString());
            jdbc.update("""
                    insert into category (id, tenant_id, catalog_id, parent_id, name, path)
                    values (?, ?, ?, null, 'Intrusa', 'intrusa')
                    """, UUID.randomUUID(), a, catalogA);
        })).isInstanceOf(DataAccessException.class);

        // Desde el tenant B, el catalogo y la categoria de A no existen.
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(b)) {
            assertThat(catalogService.listCatalogs()).isEmpty();
            assertThatThrownBy(() -> catalogService.listCategories(catalogA))
                    .isInstanceOf(DomainException.class)
                    .extracting(error -> ((DomainException) error).errorCode())
                    .isEqualTo(ErrorCode.NOT_FOUND);
            assertThatThrownBy(() -> catalogService.listAttributes(catalogA))
                    .isInstanceOf(DomainException.class);
            assertThat(categoryA).isNotNull();
        }
    }

    @Test
    void mover_recalcula_el_subarbol_en_postgres_y_el_ciclo_es_422() {
        UUID a = crearTenant("CAT");
        UUID actor = UUID.randomUUID();
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(a)) {
            UUID catalogId = catalogService.createCatalog(new CreateCatalogRequest("Catálogo Árbol", "COP", null), actor).id();
            UUID root = catalogService.createCategory(catalogId, new CreateCategoryRequest("Portátiles", null), actor).id();
            UUID laptops = catalogService.createCategory(catalogId,
                    new CreateCategoryRequest("Laptops", root), actor).id();
            UUID pro = catalogService.createCategory(catalogId, new CreateCategoryRequest("Pro", laptops), actor).id();

            assertThat(path(a, pro)).isEqualTo("portatiles/laptops/pro");

            // Mover Laptops a la raiz: el subarbol se recalcula con substring/concat sobre PostgreSQL.
            catalogService.moveCategory(laptops, new MoveCategoryRequest(null), actor);
            assertThat(path(a, laptops)).isEqualTo("laptops");
            assertThat(path(a, pro)).isEqualTo("laptops/pro");
            assertThat(path(a, root)).isEqualTo("portatiles");

            // Ahora Pro es descendiente de Laptops: mover Laptops bajo Pro es ciclo.
            assertThatThrownBy(() -> catalogService.moveCategory(laptops, new MoveCategoryRequest(pro), actor))
                    .isInstanceOf(DomainException.class)
                    .extracting(error -> ((DomainException) error).errorCode())
                    .isEqualTo(ErrorCode.CATEGORY_CYCLE);
        }
    }

    /** Lee el path con la RLS del tenant fijada en la transaccion (fuera de ella app.tenant_id no existe). */
    private String path(UUID tenantId, UUID categoryId) {
        return transactions.execute(status -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
            return jdbc.queryForObject("select path from category where id = ?", String.class, categoryId);
        });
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
