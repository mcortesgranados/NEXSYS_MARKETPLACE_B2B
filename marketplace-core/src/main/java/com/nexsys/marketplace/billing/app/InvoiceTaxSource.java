package com.nexsys.marketplace.billing.app;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/** Resuelve el pais de consumo y los datos fiscales del SKU para calcular la factura. */
@Component
public class InvoiceTaxSource {

    private final JdbcTemplate jdbc;

    public InvoiceTaxSource(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public String country(UUID tenantId, UUID endCustomerId) {
        if (endCustomerId == null) {
            return "CO";
        }
        List<String> values = jdbc.query(
                "select country from end_customer where tenant_id = ? and id = ?",
                (rs, rowNum) -> rs.getString(1), tenantId, endCustomerId);
        return values.stream().filter(value -> value != null && !value.isBlank()).findFirst().orElse("CO");
    }

    public String skuName(UUID tenantId, UUID skuId) {
        List<String> values = jdbc.query(
                "select name from sku where tenant_id = ? and id = ?",
                (rs, rowNum) -> rs.getString(1), tenantId, skuId);
        return values.stream().filter(value -> value != null && !value.isBlank()).findFirst()
                .orElse("SKU " + skuId);
    }

    public String taxCategory(UUID tenantId, UUID skuId) {
        List<String> values = jdbc.query(
                "select tax_category from sku where tenant_id = ? and id = ?",
                (rs, rowNum) -> rs.getString(1), tenantId, skuId);
        return values.stream().filter(value -> value != null && !value.isBlank()).findFirst().orElse("STANDARD");
    }
}
