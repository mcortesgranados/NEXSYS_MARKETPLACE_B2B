package com.nexsys.marketplace.ordering.api;

import com.nexsys.marketplace.ordering.app.AddCartLineRequest;
import com.nexsys.marketplace.ordering.app.CartResponse;
import com.nexsys.marketplace.ordering.app.CartService;
import com.nexsys.marketplace.ordering.app.CreateCartRequest;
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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Carrito del partner (WF-22): alta, lineas con precio calculado por Pricing, baja de linea, recalculo
 * y consulta. Escrituras con {@code quote:create} (ADMIN, SALES_MANAGER, SALES, RESELLER); lecturas con
 * {@code quote:read}.
 */
@RestController
@Tag(name = "Carrito", description = "Carrito con recalculo y expiracion (WF-22)")
public class CartController {

    private static final String PROBLEM = "application/problem+json";
    private static final String WRITE = "hasAnyRole('ADMIN', 'SALES_MANAGER', 'SALES', 'RESELLER')";

    private final CartService cartService;

    public CartController(CartService cartService) {
        this.cartService = cartService;
    }

    @PostMapping("/api/v1/carts")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "quote", action = "create")
    @Operation(operationId = "createCart", summary = "Crea un carrito ACTIVE para un partner",
            description = "Vence a las 72 h por defecto (nexsys.cart.ttl-hours). Moneda ISO-3 (COP por defecto).")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Carrito creado",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = CartResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public CartResponse create(@Valid @RequestBody CreateCartRequest request) {
        return cartService.create(request, ActorId.current());
    }

    @PostMapping("/api/v1/carts/{id}/lines")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "quote", action = "create")
    @Operation(operationId = "addCartLine", summary = "Agrega o actualiza una linea del carrito",
            description = "Pide un PriceCalculation nuevo a Pricing (nunca recalcula en el portal), copia su "
                    + "vigencia y registra la disponibilidad observada si existe. Misma SKU y plazo: reemplaza "
                    + "cantidad y precio. Carrito vencido: 409 CART_EXPIRED.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Carrito con la linea",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = CartResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "CART_EXPIRED | ILLEGAL_STATE_TRANSITION",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "PRICE_NOT_FOUND | SUBSCRIPTION_TERM_REQUIRED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public CartResponse addLine(@PathVariable UUID id, @Valid @RequestBody AddCartLineRequest request) {
        return cartService.addLine(id, request, ActorId.current());
    }

    @DeleteMapping("/api/v1/carts/{id}/lines/{lineId}")
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "quote", action = "create")
    @Operation(operationId = "removeCartLine", summary = "Quita una linea del carrito",
            description = "404 NOT_FOUND si la linea no cuelga de ese carrito.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Carrito sin la linea",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = CartResponse.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public CartResponse removeLine(@PathVariable UUID id, @PathVariable UUID lineId) {
        return cartService.removeLine(id, lineId, ActorId.current());
    }

    @PostMapping("/api/v1/carts/{id}/recalculate")
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "quote", action = "create")
    @Operation(operationId = "recalculateCart", summary = "Recalcula las lineas con precio vencido",
            description = "Solo las lineas cuyo priceValidUntil ya paso piden un PriceCalculation nuevo y quedan "
                    + "repriced; las demas no cambian. Los calculos anteriores no se modifican.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Carrito recalculado",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = CartResponse.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "CART_EXPIRED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public CartResponse recalculate(@PathVariable UUID id) {
        return cartService.recalculate(id, ActorId.current());
    }

    @GetMapping("/api/v1/carts/{id}")
    @RequiresPolicy(resource = "quote", action = "read")
    @Operation(operationId = "getCart", summary = "Consulta un carrito con sus lineas")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Carrito",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = CartResponse.class))),
            @ApiResponse(responseCode = "403", description = "NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public CartResponse get(@PathVariable UUID id) {
        return cartService.get(id);
    }
}
