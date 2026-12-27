package com.nexsys.marketplace.support;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * WF-01/WF-03/WF-04/WF-26: PostgreSQL real; Flyway aplica V1, V2, V3 y V14 (salto intencional de V4..V13,
 * reservados en 06 para E2..E7), Hibernate valida el mapeo y la aplicacion corre con un rol sin
 * privilegios de bypass.
 */
class PostgresSchemaTest extends AbstractPostgresTest {

    private static final Set<String> TABLAS_ESPERADAS = Set.of(
            "tenant", "partner", "product", "sku", "price_list", "price_list_item", "audit_event", "outbox_event",
            "idempotency_record", "inbox_message", "audit_chain_head",
            "sales_order", "sales_order_line", "order_status_history", "order_fulfillment",
            "user_account", "role", "permission", "role_permission", "user_role", "api_credential",
            "access_policy", "manufacturer", "manufacturer_program", "manufacturer_authorization", "certification",
            "supplier", "supplier_product", "supplier_purchase_order", "partner_contact", "partner_address", "end_customer",
            "contract", "contract_rule", "contract_commitment",
            "catalog", "category", "product_attribute",
            "sku_attribute_value", "bundle", "bundle_item", "product_document", "product_equivalence",
            "price_calculation", "discount_policy", "discount_approval", "currency_config", "fx_rate", "tax_rate", "inventory_node", "stock_item", "stock_movement",
            "availability_promise", "stock_reservation", "backorder", "cart", "cart_line", "quote", "quote_version", "quote_line", "quote_transition", "quote_approval");

    @Autowired
    private DataSource dataSource;

    @Test
    void levanta_postgres_aplica_v1_a_v3_y_corre_con_rol_sin_bypass() throws Exception {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {

            try (ResultSet rs = statement.executeQuery("select current_setting('server_version_num')::int")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).as("version mayor de PostgreSQL").isGreaterThanOrEqualTo(160000);
            }

            try (ResultSet rs = statement.executeQuery("""
                    select current_user, r.rolsuper, r.rolbypassrls
                    from pg_roles r where r.rolname = current_user""")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getString(1)).isEqualTo("marketplace_app");
                assertThat(rs.getBoolean(2)).as("superusuario").isFalse();
                assertThat(rs.getBoolean(3)).as("BYPASSRLS").isFalse();
            }

            try (ResultSet rs = statement.executeQuery(
                    "select count(*) from flyway_schema_history where success = true")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).as("migraciones aplicadas").isGreaterThanOrEqualTo(3);
            }

            Set<String> tables = new HashSet<>();
            try (ResultSet rs = statement.executeQuery(
                    "select table_name from information_schema.tables where table_schema = 'public'")) {
                while (rs.next()) {
                    tables.add(rs.getString(1));
                }
            }
            assertThat(tables).containsAll(TABLAS_ESPERADAS);
        }
    }
}
