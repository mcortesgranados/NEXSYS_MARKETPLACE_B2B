package com.nexsys.marketplace.catalog.app;

import com.nexsys.marketplace.catalog.domain.ProductDocument;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Vista HTTP de un documento de producto (WF-10). */
public record ProductDocumentResponse(UUID id, String type, String url, String version, LocalDate validFrom,
                                      Instant createdAt) {

    public static ProductDocumentResponse from(ProductDocument document) {
        return new ProductDocumentResponse(document.getId(), document.getType().name(), document.getUrl(),
                document.getVersion(), document.getValidFrom(), document.getCreatedAt());
    }
}
