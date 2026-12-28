package com.nexsys.marketplace.ordering.api;

import com.nexsys.marketplace.ordering.app.CreateQuoteRequest;
import com.nexsys.marketplace.ordering.app.OrderResponse;
import com.nexsys.marketplace.ordering.app.QuoteConversionService;
import com.nexsys.marketplace.ordering.app.QuoteDecisionRequest;
import com.nexsys.marketplace.ordering.app.QuoteLifecycleService;
import com.nexsys.marketplace.ordering.app.QuotePageResponse;
import com.nexsys.marketplace.ordering.app.QuoteResponse;
import com.nexsys.marketplace.ordering.app.QuoteTransitionResponse;
import com.nexsys.marketplace.ordering.app.QuoteService;
import com.nexsys.marketplace.ordering.app.QuoteVersionRequest;
import com.nexsys.marketplace.shared.api.ActorId;
import com.nexsys.marketplace.shared.api.Idempotent;
import com.nexsys.marketplace.shared.idempotency.app.IdempotencyService;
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
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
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

    private static final String DECIDE = "hasAnyRole('ADMIN', 'SALES_MANAGER')";
    private static final String SELL = "hasAnyRole('ADMIN', 'SALES_MANAGER', 'SALES')";

    private final QuoteService quoteService;
    private final QuoteLifecycleService lifecycle;
    private final QuoteConversionService conversion;

    public QuoteController(QuoteService quoteService, QuoteLifecycleService lifecycle,
                           QuoteConversionService conversion) {
        this.quoteService = quoteService;
        this.lifecycle = lifecycle;
        this.conversion = conversion;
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

    @GetMapping("/api/v1/quotes")
    @RequiresPolicy(resource = "quote", action = "read")
    @Operation(operationId = "listQuotes", summary = "Lista las cotizaciones del tenant (mas recientes primero)",
            description = "Filtro opcional por status; paginacion page/size (size 1..100). Cada fila trae la version vigente.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Pagina de cotizaciones",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = QuotePageResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public QuotePageResponse listQuotes(@RequestParam(required = false) String status,
                                        @RequestParam(required = false) Integer page,
                                        @RequestParam(required = false) Integer size) {
        return quoteService.list(status, page, size);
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

    @PostMapping("/api/v1/quotes/{id}/request-approval")
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "quote", action = "create")
    @Operation(operationId = "requestQuoteApproval", summary = "Pasa la cotizacion DRAFT a PENDING_APPROVAL")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Cotizacion en PENDING_APPROVAL",
                    headers = @Header(name = "ETag", description = "Numero de version vigente"),
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = QuoteResponse.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<QuoteResponse> requestApproval(@PathVariable UUID id) {
        return ok(lifecycle.requestApproval(id, ActorId.current()));
    }

    @PostMapping("/api/v1/quotes/{id}/approve")
    @PreAuthorize(DECIDE)
    @RequiresPolicy(resource = "quote", action = "create")
    @Operation(operationId = "approveQuote", summary = "Aprueba la cotizacion y emite la version N+1 recalculada",
            description = "Solo ADMIN o SALES_MANAGER. La version vigente queda SUPERSEDED e intacta; la N+1 nace de "
                    + "replicar sus lineas. Una version ya decidida es 409 CONFLICT.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Cotizacion APPROVED con la version N+1",
                    headers = @Header(name = "ETag", description = "Numero de version vigente"),
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = QuoteResponse.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION | CONFLICT | PRICE_EXPIRED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<QuoteResponse> approve(@PathVariable UUID id,
                                                 @Valid @RequestBody(required = false) QuoteDecisionRequest request) {
        return ok(lifecycle.approve(id, request, ActorId.current()));
    }

    @PostMapping("/api/v1/quotes/{id}/reject")
    @PreAuthorize(DECIDE)
    @RequiresPolicy(resource = "quote", action = "create")
    @Operation(operationId = "rejectQuote", summary = "Rechaza la cotizacion en PENDING_APPROVAL")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Cotizacion REJECTED",
                    headers = @Header(name = "ETag", description = "Numero de version vigente"),
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = QuoteResponse.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION | CONFLICT",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<QuoteResponse> reject(@PathVariable UUID id,
                                                @Valid @RequestBody(required = false) QuoteDecisionRequest request) {
        return ok(lifecycle.reject(id, request, ActorId.current()));
    }

    @PostMapping("/api/v1/quotes/{id}/send")
    @PreAuthorize(SELL)
    @RequiresPolicy(resource = "quote", action = "create")
    @Operation(operationId = "sendQuote", summary = "Envia la cotizacion APPROVED al partner (SENT)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Cotizacion SENT",
                    headers = @Header(name = "ETag", description = "Numero de version vigente"),
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = QuoteResponse.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<QuoteResponse> send(@PathVariable UUID id) {
        return ok(lifecycle.send(id, ActorId.current()));
    }

    @PostMapping("/api/v1/quotes/{id}/accept")
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "quote", action = "create")
    @Operation(operationId = "acceptQuote", summary = "El partner acepta la cotizacion SENT (ACCESPTED)",
            description = "Solo desde SENT y con now < validUntil; si la vigencia paso responde 409 QUOTE_EXPIRED sin "
                    + "cambiar el estado. SENT -> CONVERTED directo es 409 ILLEGAL_STATE_TRANSITION.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Cotizacion ACCEPTED",
                    headers = @Header(name = "ETag", description = "Numero de version vigente"),
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = QuoteResponse.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION | QUOTE_EXPIRED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<QuoteResponse> accept(@PathVariable UUID id) {
        return ok(lifecycle.accept(id, ActorId.current()));
    }

    @PostMapping("/api/v1/quotes/{id}/cancel")
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "quote", action = "create")
    @Operation(operationId = "cancelQuote", summary = "Cancela una cotizacion viva (CANCELLED)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Cotizacion CANCELLED",
                    headers = @Header(name = "ETag", description = "Numero de version vigente"),
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = QuoteResponse.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<QuoteResponse> cancel(@PathVariable UUID id,
                                                @Valid @RequestBody(required = false) QuoteDecisionRequest request) {
        return ok(lifecycle.cancel(id, request, ActorId.current()));
    }

    @GetMapping("/api/v1/quotes/{id}/transitions")
    @RequiresPolicy(resource = "quote", action = "read")
    @Operation(operationId = "listQuoteTransitions", summary = "Historial de estados de la cotizacion")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Transiciones en orden cronologico",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = QuoteTransitionResponse.class))),
            @ApiResponse(responseCode = "403", description = "NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<java.util.List<QuoteTransitionResponse>> transitions(@PathVariable UUID id) {
        return ResponseEntity.ok(lifecycle.transitions(id));
    }

    @PostMapping("/api/v1/quotes/{id}/versions/{versionNumber}/convert")
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "quote", action = "create")
    @Idempotent
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "convertQuote", summary = "Convierte la version aceptada en orden de venta (WF-25)",
            description = "Exige Idempotency-Key. Solo una cotizacion ACCEPTED y su version vigente; la orden nace "
                    + "PENDING_VALIDATION con los precios congelados de la version y la cotizacion pasa a CONVERTED. "
                    + "Sin clave -> 400 IDEMPOTENCY_KEY_REQUIRED; estado distinto de ACCEPTED -> 409 QUOTE_NOT_ACCEPTED; "
                    + "segunda conversion -> 409 QUOTE_ALREADY_CONVERTED; vigencia vencida -> 409 QUOTE_EXPIRED.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Orden creada desde la version aceptada",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = OrderResponse.class))),
            @ApiResponse(responseCode = "400", description = "IDEMPOTENCY_KEY_REQUIRED | VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: cotizacion o version inexistente en el tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "QUOTE_NOT_ACCEPTED | QUOTE_ALREADY_CONVERTED | QUOTE_EXPIRED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "IDEMPOTENCY_KEY_REUSED: la clave ya se uso con otro cuerpo",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public OrderResponse convertQuote(@PathVariable UUID id, @PathVariable int versionNumber,
                                      @RequestHeader(value = IdempotencyService.HEADER, required = false) String idempotencyKey) {
        return conversion.convert(id, versionNumber, idempotencyKey, ActorId.current());
    }

    private ResponseEntity<QuoteResponse> ok(QuoteResponse response) {
        return ResponseEntity.ok().eTag(etag(response.versionNumber())).body(response);
    }
    private static String etag(int versionNumber) {
        return "\"" + versionNumber + "\"";
    }
}
