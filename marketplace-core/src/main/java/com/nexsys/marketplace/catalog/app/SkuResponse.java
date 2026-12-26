package com.nexsys.marketplace.catalog.app;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Vista HTTP de un SKU (WF-10) con sus atributos normalizados. */
public record SkuResponse(UUID id, String skuCode, String name, String uom, String taxCategory, String licenseType,
                          Integer termMonths, String status, JsonNode attributes, long version, Instant createdAt,
                          List<SkuAttributeValueResponse> attributeValues) {
}
