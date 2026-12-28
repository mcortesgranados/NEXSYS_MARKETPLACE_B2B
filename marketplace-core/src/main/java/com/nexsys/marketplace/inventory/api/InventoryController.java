package com.nexsys.marketplace.inventory.api;

import com.nexsys.marketplace.inventory.app.AdjustStockRequest;
import com.nexsys.marketplace.inventory.app.AvailabilityResponse;
import com.nexsys.marketplace.inventory.app.AvailabilityService;
import com.nexsys.marketplace.inventory.app.BackorderRequest;
import com.nexsys.marketplace.inventory.app.BackorderResponse;
import com.nexsys.marketplace.inventory.app.InventoryNodeResponse;
import com.nexsys.marketplace.inventory.app.InventoryService;
import com.nexsys.marketplace.inventory.app.ObservePromiseRequest;
import com.nexsys.marketplace.inventory.app.RegisterNodeRequest;
import com.nexsys.marketplace.inventory.app.StockMovementRequest;
import com.nexsys.marketplace.inventory.app.StockReservationService;
import com.nexsys.marketplace.inventory.app.StockResponse;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Inventario y disponibilidad (WF-19, WF-20, WF-21): nodos, entradas, salidas, ajustes, observaciones de
 * disponibilidad, backorders y consulta de ATP. Escriben ADMIN y SALES_MANAGER ({@code inventory:write});
 * leen los roles con {@code inventory:read} (RESELLER incluido para la disponibilidad del portal).
 */
@RestController
@Tag(name = "Inventario", description = "Nodos, stock, disponibilidad observada y backorders (E6)")
public class InventoryController {

    private static final String PROBLEM = "application/problem+json";
    private static final String WRITE = "hasAnyRole('ADMIN', 'SALES_MANAGER')";

    private final InventoryService inventoryService;
    private final StockReservationService reservationService;
    private final AvailabilityService availabilityService;

    public InventoryController(InventoryService inventoryService, StockReservationService reservationService,
                               AvailabilityService availabilityService) {
        this.inventoryService = inventoryService;
        this.reservationService = reservationService;
        this.availabilityService = availabilityService;
    }

    @PostMapping("/api/v1/inventory/nodes")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "inventory", action = "write")
    @Operation(operationId = "registerInventoryNode", summary = "Registra un nodo de inventario",
            description = "Nodo WAREHOUSE, DROP_SHIP, MANUFACTURER o VIRTUAL; menor priority = preferido al reservar. "
                    + "Codigo unico por tenant (409 CONFLICT si se repite).")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Nodo creado",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = InventoryNodeResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "CONFLICT",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public InventoryNodeResponse registerNode(@Valid @RequestBody RegisterNodeRequest request) {
        return InventoryNodeResponse.from(inventoryService.registerNode(request, ActorId.current()));
    }

    @PostMapping("/api/v1/inventory/stock/receive")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "inventory", action = "write")
    @Operation(operationId = "receiveStock", summary = "Registra una entrada de stock (IN)",
            description = "Crea el stock del nodo y SKU si no existe y suma quantity a on_hand; deja un StockMovement IN.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Stock actualizado",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = StockResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: nodo inexistente en el tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION: nodo INACTIVE",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public StockResponse receive(@Valid @RequestBody StockMovementRequest request) {
        return StockResponse.from(inventoryService.receive(request, ActorId.current()));
    }

    @PostMapping("/api/v1/inventory/stock/outbound")
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "inventory", action = "write")
    @Operation(operationId = "recordStockOutbound", summary = "Registra una salida de stock (OUT)",
            description = "Resta quantity de on_hand; si deja on_hand por debajo de reserved + allocated + safety_stock "
                    + "responde 409 INSUFFICIENT_STOCK y no cambia nada.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Stock actualizado",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = StockResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "INSUFFICIENT_STOCK",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public StockResponse outbound(@Valid @RequestBody StockMovementRequest request) {
        return StockResponse.from(inventoryService.outbound(request, ActorId.current()));
    }

    @PostMapping("/api/v1/inventory/stock/adjust")
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "inventory", action = "write")
    @Operation(operationId = "adjustStock", summary = "Ajusta el stock con motivo obligatorio (ADJUST)",
            description = "Suma delta (con signo, distinto de cero) a on_hand con reason obligatorio; 409 INSUFFICIENT_STOCK "
                    + "si el resultado queda por debajo de reserved + allocated + safety_stock.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Stock ajustado",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = StockResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "INSUFFICIENT_STOCK",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public StockResponse adjust(@Valid @RequestBody AdjustStockRequest request) {
        return StockResponse.from(inventoryService.adjust(request, ActorId.current()));
    }

    @GetMapping("/api/v1/inventory/stock")
    @RequiresPolicy(resource = "inventory", action = "read")
    @Operation(operationId = "getStock", summary = "Consulta el stock de un nodo y SKU")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Stock del nodo y SKU",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = StockResponse.class))),
            @ApiResponse(responseCode = "403", description = "NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public StockResponse getStock(@RequestParam UUID nodeId, @RequestParam UUID skuId) {
        return StockResponse.from(inventoryService.getStock(nodeId, skuId));
    }

    @PutMapping("/api/v1/inventory/promises")
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "inventory", action = "write")
    @Operation(operationId = "observeAvailability", summary = "Registra una observacion de disponibilidad (ATP)",
            description = "Guarda ATP, leadTimeDays, backorderAllowed y source por SKU y nodo con observedAt = ahora (el "
                    + "servicio de disponibilidad nunca devuelve ATP sin observedAt).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Disponibilidad observada",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = AvailabilityResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: nodo inexistente en el tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public AvailabilityResponse observe(@Valid @RequestBody ObservePromiseRequest request) {
        var promise = inventoryService.observe(request, ActorId.current());
        return new AvailabilityResponse(promise.getSkuId(), promise.getAtp(), promise.getLeadTimeDays(),
                promise.getObservedAt().toString(), promise.getSource(), promise.isBackorderAllowed());
    }

    @PostMapping("/api/v1/inventory/backorders")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "inventory", action = "write")
    @Operation(operationId = "createBackorder", summary = "Crea un backorder para una linea sin ATP",
            description = "Solo si una promesa observada del SKU tiene backorderAllowed = true (si no, 409 "
                    + "BACKORDER_NOT_ALLOWED); unico OPEN por linea (409 CONFLICT).")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Backorder creado",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = BackorderResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "BACKORDER_NOT_ALLOWED | CONFLICT",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public BackorderResponse createBackorder(@Valid @RequestBody BackorderRequest request) {
        return BackorderResponse.from(reservationService.createBackorder(request, ActorId.current()));
    }

    @PostMapping("/api/v1/inventory/backorders/orders/{orderId}/resolve")
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "inventory", action = "write")
    @Operation(operationId = "resolveBackorders", summary = "Resuelve los backorders OPEN de una orden cuando llega stock (WF-28)",
            description = "Recorre los backorder OPEN de la orden; por cada uno intenta reservar (hold + confirm) y, si hay ATP, lo marca RESOLVED y publica InventoryReserved con orderLineId y reservationId. Devuelve los backorders resueltos (vacio si aun no hay stock).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Backorders resueltos en esta pasada",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = BackorderResponse.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public java.util.List<BackorderResponse> resolveBackorders(@PathVariable UUID orderId) {
        return reservationService.resolveBackorders(orderId, ActorId.current()).stream()
                .map(BackorderResponse::from).toList();
    }

    @GetMapping("/api/v1/availability/{skuId}")
    @RequiresPolicy(resource = "inventory", action = "read")
    @Operation(operationId = "getAvailability", summary = "Consulta la disponibilidad observada de un SKU",
            description = "ATP sumado de las promesas observadas del SKU con observedAt y source de la observacion mas "
                    + "reciente, leadTimeDays minimo y backorderAllowed si alguna promesa lo permite; 404 si no hay ninguna "
                    + "observacion (nunca se devuelve ATP sin observedAt).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Disponibilidad observada",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = AvailabilityResponse.class))),
            @ApiResponse(responseCode = "403", description = "NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: sin disponibilidad observada",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public AvailabilityResponse availability(@PathVariable UUID skuId,
                                             @RequestParam(required = false) UUID partnerId) {
        return availabilityService.get(skuId, partnerId);
    }
}
