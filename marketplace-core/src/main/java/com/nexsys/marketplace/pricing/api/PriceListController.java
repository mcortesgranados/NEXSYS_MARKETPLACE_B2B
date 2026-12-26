package com.nexsys.marketplace.pricing.api;

import com.nexsys.marketplace.pricing.app.AddPriceListItemRequest;
import com.nexsys.marketplace.pricing.app.AddPriceRuleRequest;
import com.nexsys.marketplace.pricing.app.CreatePriceListRequest;
import com.nexsys.marketplace.pricing.app.PriceListResponse;
import com.nexsys.marketplace.pricing.app.PriceListService;
import com.nexsys.marketplace.shared.api.ActorId;
import com.nexsys.marketplace.shared.security.RequiresPolicy;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Listas de precios y reglas (WF-16): alta en DRAFT, items, reglas, publicacion y revision. Escriben
 * ADMIN y SALES_MANAGER ({@code pricing:write}); leen los roles con {@code pricing:read}.
 */
@RestController
@RequestMapping("/api/v1/price-lists")
@Tag(name = "Listas de precios", description = "Listas de precios versionadas, items y reglas (WF-16)")
public class PriceListController {

    private static final String PROBLEM = "application/problem+json";
    private static final String WRITE = "hasAnyRole('ADMIN', 'SALES_MANAGER')";

    private final PriceListService priceListService;

    public PriceListController(PriceListService priceListService) {
        this.priceListService = priceListService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "pricing", action = "write")
    @Operation(operationId = "createPriceList", summary = "Crea una lista de precios en DRAFT",
            description = "Crea la lista en DRAFT con revision 1; puede marcarse como lista de contrato (contractId), por "
                    + "tier de partner (partnerTier) o publica (isPublic). Solo se edita en DRAFT.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Lista creada en DRAFT",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = PriceListResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public PriceListResponse create(@Valid @RequestBody CreatePriceListRequest request) {
        return priceListService.create(request, ActorId.current());
    }

    @GetMapping("/{id}")
    @RequiresPolicy(resource = "pricing", action = "read")
    @Operation(operationId = "getPriceList", summary = "Consulta una lista de precios con items y reglas")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Lista de precios",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = PriceListResponse.class))),
            @ApiResponse(responseCode = "403", description = "NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public PriceListResponse get(@PathVariable UUID id) {
        return priceListService.get(id);
    }

    @PostMapping("/{id}/items")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "pricing", action = "write")
    @Operation(operationId = "addPriceListItem", summary = "Agrega un item a una lista en DRAFT",
            description = "Agrega un precio para un SKU con cantidad minima, termino opcional, base (PER_UNIT, PER_SEAT, "
                    + "PER_TERM) y prioridad. Una lista publicada o inactiva no se edita: 409 ILLEGAL_STATE_TRANSITION.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Item agregado",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = PriceListResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION | CONFLICT",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public PriceListResponse addItem(@PathVariable UUID id, @Valid @RequestBody AddPriceListItemRequest request) {
        return priceListService.addItem(id, request, ActorId.current());
    }

    @PostMapping("/{id}/rules")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "pricing", action = "write")
    @Operation(operationId = "addPriceRule", summary = "Agrega una regla de precio a una lista en DRAFT",
            description = "Regla con tipo (VOLUME, PARTNER_TIER, PROMOTION, CONTRACT, DEAL), ambito (SKU, PRODUCT, CATEGORY, "
                    + "MANUFACTURER), condicion opcional {\"minQuantity\": N}, ajuste PERCENT (<100) o FIXED (por unidad), "
                    + "prioridad 0..1000, stackable y vigencia opcional. Solo en DRAFT.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Regla agregada",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = PriceListResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public PriceListResponse addRule(@PathVariable UUID id, @Valid @RequestBody AddPriceRuleRequest request) {
        return priceListService.addRule(id, request, ActorId.current());
    }

    @PostMapping("/{id}/publish")
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "pricing", action = "write")
    @Operation(operationId = "publishPriceList", summary = "Publica una lista en DRAFT",
            description = "Pasa la lista a ACTIVE (exige al menos un item), conserva su revision y escribe PriceListPublished "
                    + "en el outbox. Una lista ya publicada o inactiva es 409 ILLEGAL_STATE_TRANSITION.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Lista ACTIVE",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = PriceListResponse.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public PriceListResponse publish(@PathVariable UUID id) {
        return priceListService.publish(id, ActorId.current());
    }

    @PostMapping("/{id}/revise")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "pricing", action = "write")
    @Operation(operationId = "revisePriceList", summary = "Crea una nueva revision DRAFT de una lista ACTIVE",
            description = "Desactiva la lista ACTIVE y crea un DRAFT con revision + 1 copiando items y reglas; al publicarlo "
                    + "pasa a ser la version vigente. Solo aplica a listas ACTIVE (si no, 409 ILLEGAL_STATE_TRANSITION).")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Borrador de la nueva revision",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = PriceListResponse.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public PriceListResponse revise(@PathVariable UUID id) {
        return priceListService.revise(id, ActorId.current());
    }
}
