package com.nexsys.marketplace.catalog.api;

import com.nexsys.marketplace.catalog.app.CatalogQueryService;
import com.nexsys.marketplace.catalog.app.CatalogSearchResponse;
import com.nexsys.marketplace.shared.security.RequiresPolicy;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Busqueda del catalogo para un partner (WF-11). Exige {@code catalog:read} (lo traen todos los roles de
 * la matriz base, RESELLER incluido); el resultado solo contiene SKU de fabricantes con autorizacion
 * vigente y contrato activo para el partner: un partner sin autorizacion recibe una pagina vacia con
 * {@code eligibleCount = 0}, no un {@code 403}.
 */
@RestController
@RequestMapping("/api/v1/catalog")
@Tag(name = "Busqueda de catalogo", description = "Busqueda de SKU publicados y elegibles para un partner, con facetas")
public class CatalogSearchController {

    private static final String PROBLEM = "application/problem+json";

    private final CatalogQueryService catalogQueryService;

    public CatalogSearchController(CatalogQueryService catalogQueryService) {
        this.catalogQueryService = catalogQueryService;
    }

    @GetMapping("/search")
    @RequiresPolicy(resource = "catalog", action = "read")
    @Operation(operationId = "searchCatalog", summary = "Busca SKU publicados y elegibles para el partner",
            description = "Filtra por q (texto libre normalizado: cada palabra debe aparecer en el nombre del producto, "
                    + "sus SKU o sus atributos), attrs (codigo=valor separados por coma, AND; p. ej. ram_gb=16,storage_gb=512), "
                    + "categoryId (incluye subarbol), manufacturerId y pagina. Solo devuelve SKU ACTIVE de productos "
                    + "PUBLISHED de fabricantes con autorizacion vigente y contrato ACTIVE para el partner en la fecha "
                    + "actual; un partner sin autorizacion recibe items vacios y eligibleCount 0 (no 403). facets cuenta "
                    + "por atributo filtrable sobre el conjunto elegible y filtrado; eligibleCount es el total de SKU "
                    + "elegibles del partner sin filtros.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Pagina de SKU elegibles con facetas",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = CatalogSearchResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED: falta partnerId, attrs mal formado, pagina o tamano fuera de rango",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: partner o categoria inexistente en el tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public CatalogSearchResponse search(@RequestParam(required = false) String q,
                                        @RequestParam(required = false) String attrs,
                                        @RequestParam(required = false) UUID categoryId,
                                        @RequestParam(required = false) UUID manufacturerId,
                                        @RequestParam(required = false) UUID skuId,
                                        @RequestParam UUID partnerId,
                                        @RequestParam(required = false) Integer page,
                                        @RequestParam(required = false) Integer size) {
        return catalogQueryService.search(q, attrs, categoryId, manufacturerId, partnerId, page, size, skuId);
    }
}
