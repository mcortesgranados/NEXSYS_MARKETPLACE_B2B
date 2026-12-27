package com.nexsys.marketplace.ordering.api;

import com.nexsys.marketplace.ordering.app.CreateQuoteRequest;
import com.nexsys.marketplace.ordering.app.QuoteResponse;
import com.nexsys.marketplace.ordering.app.QuoteService;
import com.nexsys.marketplace.ordering.app.QuoteVersionRequest;
import com.nexsys.marketplace.shared.api.ActorId;
import com.nexsys.marketplace.shared.security.RequiresPolicy;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Cotizacion versionada (WF-23): crear desde un carrito, crear version nueva (cambia cantidad o lineas y
 * marca la anterior SUPERSEDED), y leer version actual o historica. No hay PUT ni PATCH: el recurso es
 * inmutable y Spring responde 405; cada GET/POST devuelve ETag con el numero de version.
 */
@RestController
@Tag(name = "Cotizaciones", description = "Cotizacion versionada e inmutable (WF-23)")
public class QuoteController {

    private static final String PROBLEM = "application/problem+json";
    private static final String WRITE = "hasAnyRole('ADMIN', 'SALES_MANAGER', 'SALES', 'RESELLER')";

    private final QuoteService quoteService;

    public QuoteController(QuoteService quoteService) {
        this.quoteService = quoteService;
    }

    @PostMapping("/api/v1/quotes")
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "quote", action = "create")
    @Operation(operationId = "createQuote", summary = "Crea una cotizacion (version 1) desde un carrito",
            description = "Congela las lineas, precios y disponibilidad del carrito; lo marca CONVERTED. Linea con precio "
                    + "vencido: 409 PRICE_EXPIRED. Carrito vacio: 400 VALIDATION_FAILED.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Cotizacion creada (ETag = version)",
                    headers = @Header(name = "ETag", description = "Numero de version vigente"),
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = QuoteResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: carrito inexistente en el tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "CART_EXPIRED | PRICE_EXPIRED | CONFLICT: ya no ACTIVE",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<QuoteResponse> create(@Valid @RequestBody CreateQuoteRequest request) {
        QuoteResponse response = quoteService.createFromCart(request, ActorId.current());
        return ResponseEntity.status(HttpStatus.CREATED).eTag(etag(response.versionNumber())).body(response);
    }

    @PostMapping("/api/v1/quotes/{id}/versions")
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "quote", action = "create")
    @Operation(operationId = "createQuoteVersion", summary = "Crea la siguiente version de la cotizacion",
            description = "Si no se envian lines replica la version vigente; cada linea pedida conserva el precio de la "
                    + "vigente si coincide SKU y plazo (409 PRICE_EXPIRED si su precio vencio) o pide un calculo nuevo a "
                    + "Pricing. La version anterior queda SUPERSEDED con sus totales y hash intactos.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Version creada (ETag = version)",
                    headers = @Header(name = "ETag", description = "Numero de version vigente"),
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = QuoteResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "PRICE_EXPIRED | ILLEGAL_STATE_TRANSITION | CONFLICT (numero de version concurrente)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<QuoteResponse> createVersion(@PathVariable UUID id,
                                                       @Valid @RequestBody(required = false) QuoteVersionRequest request) {
        QuoteResponse response = quoteService.newVersion(id, request, ActorId.current());
        return ResponseEntity.status(HttpStatus.CREATED).eTag(etag(response.versionNumber())).body(response);
    }

    @GetMapping("/api/v1/quotes/{id}")
    @RequiresPolicy(resource = "quote", action = "read")
    @Operation(operationId = "getQuote", summary = "Consulta la cotizacion y su version vigente")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Cotizacion con la version vigente (ETag = version)",
                    headers = @Header(name = "ETag", description = "Numero de version vigente"),
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = QuoteResponse.class))),
            @ApiResponse(responseCode = "403", description = "NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<QuoteResponse> get(@PathVariable UUID id) {
        QuoteResponse response = quoteService.get(id);
        return ResponseEntity.ok().eTag(etag(response.versionNumber())).body(response);
    }

    @GetMapping("/api/v1/quotes/{id}/versions/{versionNumber}")
    @RequiresPolicy(resource = "quote", action = "read")
    @Operation(operationId = "getQuoteVersion", summary = "Consulta una version historica de la cotizacion")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Version pedida (ETag = version)",
                    headers = @Header(name = "ETag", description = "Numero de version"),
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = QuoteResponse.class))),
            @ApiResponse(responseCode = "403", description = "NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<QuoteResponse> getVersion(@PathVariable UUID id, @PathVariable int versionNumber) {
        QuoteResponse response = quoteService.getVersion(id, versionNumber);
        return ResponseEntity.ok().eTag(etag(response.versionNumber())).body(response);
    }

    private static String etag(int versionNumber) {
        return "\"" + versionNumber + "\"";
    }
}
