package com.nexsys.marketplace.ordering.api;

import com.nexsys.marketplace.ordering.app.CancelOrderRequest;
import com.nexsys.marketplace.ordering.app.ConfirmOrderRequest;
import com.nexsys.marketplace.ordering.app.CreateOrderRequest;
import com.nexsys.marketplace.ordering.app.OrderResponse;
import com.nexsys.marketplace.ordering.app.OrderService;
import com.nexsys.marketplace.ordering.app.PurchaseOrderResponse;
import com.nexsys.marketplace.ordering.app.RecordCustomerPoRequest;
import com.nexsys.marketplace.shared.api.ActorId;
import com.nexsys.marketplace.shared.api.Idempotent;
import com.nexsys.marketplace.shared.idempotency.app.IdempotencyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Superficie HTTP de ordenes de venta (02 §9, WF-26).
 *
 * <p>{@code POST /api/v1/orders} es un comando {@link Idempotent}: exige {@code Idempotency-Key} y el
 * filtro de idempotencia (WF-29) devuelve la misma orden ante un reintento. {@code confirm} y
 * {@code cancel} no llevan clave porque no crean efectos: son transiciones protegidas por la maquina de
 * estados, el bloqueo optimista ({@code @Version}) y el reintento con backoff
 * ({@code 409 CONCURRENT_MODIFICATION}).</p>
 */
@RestController
@RequestMapping("/api/v1/orders")
@Tag(name = "Orders", description = "Ordenes de venta: creacion idempotente, consulta, confirmacion y cancelacion")
public class OrderController {

    private static final String PROBLEM = "application/problem+json";
    private static final String JSON = "application/json";

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Idempotent
    @Operation(operationId = "createOrder", summary = "Crea una orden en DRAFT",
            description = "Exige Idempotency-Key (UUID o ULID de 16 a 64 caracteres). Con la misma clave y el mismo cuerpo devuelve la orden original con Idempotency-Replayed: true; con otro cuerpo responde 422 IDEMPOTENCY_KEY_REUSED. Congela precios y totales, registra la primera fila del historial y escribe OrderDraftCreated en el outbox.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Orden creada (o reproducida)",
                    content = @Content(mediaType = JSON, schema = @Schema(implementation = OrderResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED: cuerpo invalido | IDEMPOTENCY_KEY_REQUIRED: falta la clave o tiene mal formato",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN: la solicitud no tiene tenant autenticado",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "IDEMPOTENCY_IN_PROGRESS: otra solicitud con la misma clave sigue en curso",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "IDEMPOTENCY_KEY_REUSED: la clave ya se uso con otro cuerpo",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @com.nexsys.marketplace.shared.security.RequiresPolicy(resource = "order", action = "create")
    public OrderResponse create(
            @RequestHeader(value = IdempotencyService.HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody CreateOrderRequest request) {
        return orderService.create(request, idempotencyKey, ActorId.current());
    }

    @GetMapping
    @Operation(operationId = "listOrders", summary = "Lista las ordenes del tenant (mas recientes primero)",
            description = "Filtro opcional por status; paginacion page/size (size 1..100). Cada fila resume la orden con su total congelado, estado de credito y cotizacion de origen si la tiene.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Pagina de ordenes",
                    content = @Content(mediaType = JSON, schema = @Schema(implementation = com.nexsys.marketplace.ordering.app.OrderPageResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED: status desconocido o page/size fuera de rango",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @com.nexsys.marketplace.shared.security.RequiresPolicy(resource = "order", action = "read")
    public com.nexsys.marketplace.ordering.app.OrderPageResponse listOrders(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return orderService.list(status, page, size);
    }

    @GetMapping("/{id}")
    @Operation(operationId = "getOrder", summary = "Consulta una orden por id")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Orden encontrada",
                    content = @Content(mediaType = JSON, schema = @Schema(implementation = OrderResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED: id con formato invalido",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: la orden no existe o no esta en el ambito del tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @com.nexsys.marketplace.shared.security.RequiresPolicy(resource = "order", action = "read")
    public OrderResponse get(@PathVariable UUID id) {
        return orderService.get(id);
    }

    @PostMapping("/{id}/confirm")
    @Operation(operationId = "confirmOrder", summary = "Confirma una orden",
            description = "Pasa la orden a PENDING_VALIDATION y luego a CONFIRMED: exige credito y reserva HELD por linea (o backorder autorizado). Escribe OrderConfirmed en el outbox. Ante conflicto de version reintenta 3 veces con backoff y luego responde 409 CONCURRENT_MODIFICATION con Retry-After: 1.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Orden confirmada",
                    content = @Content(mediaType = JSON, schema = @Schema(implementation = OrderResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: la orden no existe o no esta en el ambito del tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION | CONCURRENT_MODIFICATION | CREDIT_LIMIT_EXCEEDED | INSUFFICIENT_ATP",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @com.nexsys.marketplace.shared.security.RequiresPolicy(resource = "order", action = "confirm")
    public OrderResponse confirm(
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) ConfirmOrderRequest request) {
        ConfirmOrderRequest command = request == null ? ConfirmOrderRequest.DEFAULT : request;
        return orderService.confirm(id, command, ActorId.current());
    }

    @PostMapping("/{id}/cancel")
    @Operation(operationId = "cancelOrder", summary = "Cancela una orden",
            description = "Solo desde estados previos al cumplimiento. Libera las reservas vivas, devuelve el cupo y escribe OrderCancelled e InventoryReleased en el outbox.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Orden cancelada",
                    content = @Content(mediaType = JSON, schema = @Schema(implementation = OrderResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: la orden no existe o no esta en el ambito del tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION | CONCURRENT_MODIFICATION: la orden ya no se puede cancelar en su estado actual",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @com.nexsys.marketplace.shared.security.RequiresPolicy(resource = "order", action = "cancel")
    public OrderResponse cancel(
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) CancelOrderRequest request) {
        CancelOrderRequest command = request == null ? CancelOrderRequest.EMPTY : request;
        return orderService.cancel(id, command, ActorId.current());
    }

    @PostMapping("/{id}/allocate")
    @Operation(operationId = "allocateOrder", summary = "Asigna una orden confirmada y emite las ordenes de compra por proveedor (WF-28)",
            description = "Solo desde CONFIRMED: pasa la orden a ALLOCATED, crea un cumplimiento pendiente STOCK por linea con inventario (las lineas en BACKORDER esperan stock), escribe OrderAllocated en el outbox y emite una PO SUPPLIER en DRAFT por cada proveedor de las lineas (PurchaseOrderIssued); 409 SUPPLIER_INACTIVE si el proveedor no esta activo.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Orden asignada",
                    content = @Content(mediaType = JSON, schema = @Schema(implementation = OrderResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: la orden no existe o no esta en el ambito del tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION | CONCURRENT_MODIFICATION | SUPPLIER_INACTIVE",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @com.nexsys.marketplace.shared.security.RequiresPolicy(resource = "order", action = "confirm")
    public OrderResponse allocate(@PathVariable UUID id) {
        return orderService.allocate(id, ActorId.current());
    }

    @PostMapping("/{id}/fulfill")
    @Operation(operationId = "fulfillOrder", summary = "Marca una orden como cumplida (puente de E9)",
            description = "Solo desde ALLOCATED o PARTIALLY_FULFILLED y sin lineas OPEN/BACKORDER: pasa a FULFILLED, marca los cumplimientos DELIVERED y escribe OrderFulfilled en el outbox. WF-38 reemplaza este disparo manual por la entrega logistica real.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Orden cumplida",
                    content = @Content(mediaType = JSON, schema = @Schema(implementation = OrderResponse.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION | CONCURRENT_MODIFICATION",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @com.nexsys.marketplace.shared.security.RequiresPolicy(resource = "order", action = "confirm")
    public OrderResponse fulfill(@PathVariable UUID id) {
        return orderService.fulfill(id, ActorId.current());
    }

    @PostMapping("/{id}/customer-po")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "recordCustomerPurchaseOrder", summary = "Registra la orden de compra del cliente como documento CUSTOMER de referencia (WF-28)",
            description = "Crea una PO CUSTOMER en DRAFT con las lineas de la orden y la referencia externa; no altera totales ni estado de la orden interna. Escribe CustomerPurchaseOrderRecorded en el outbox.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "PO CUSTOMER registrada",
                    content = @Content(mediaType = JSON, schema = @Schema(implementation = PurchaseOrderResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: la orden no existe o no esta en el ambito del tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @com.nexsys.marketplace.shared.security.RequiresPolicy(resource = "order", action = "create")
    public PurchaseOrderResponse recordCustomerPo(
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) RecordCustomerPoRequest request) {
        return orderService.recordCustomerOrder(id, request == null ? null : request.externalRef(), ActorId.current());
    }
}
