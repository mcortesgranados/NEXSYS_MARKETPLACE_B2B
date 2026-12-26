package com.nexsys.marketplace.catalog.app;

import com.nexsys.marketplace.catalog.domain.ProductDocumentType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** Agrega un documento al producto (WF-10). */
public record AddProductDocumentRequest(
        @NotNull ProductDocumentType type,
        @NotBlank @Size(max = 500) String url,
        @Size(max = 32) String version,
        LocalDate validFrom) {
}
