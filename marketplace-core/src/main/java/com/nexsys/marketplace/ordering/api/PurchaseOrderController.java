package com.nexsys.marketplace.ordering.api;

import com.nexsys.marketplace.ordering.app.PurchaseOrderResponse;
import com.nexsys.marketplace.ordering.app.PurchaseOrderService;
import com.nexsys.marketplace.shared.security.RequiresPolicy;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Superficie HTTP de las ordenes de compra (WF-28): las PO {@code SUPPLIER} que se emiten al asignar una
 * orden de venta ({@code POST /api/v1/orders/{id}/allocate}) y el documento {@code CUSTOMER} de
 * referencia ({@code POST /api/v1/orders/{id}/customer-po}). Solo lectura aqui: la emision es parte de la
 * asignacion de la orden.
 */
@RestController
@RequestMapping("/api/v1/purchase-orders")
@Tag(name = "Ordenes de compra", description = "PO de proveedor emitidas al asignar una orden y PO CUSTOMER de referencia (WF-28)")
public class PurchaseOrderController {

    private static final String PROBLEM = "application/problem+json";
    private static final String JSON = "application/json";

    private final PurchaseOrderService purchaseOrderService;

    public PurchaseOrderController(PurchaseOrderService purchaseOrderService) {
        this.purchaseOrderService = purchaseOrderService;
    }

    @GetMapping
    @RequiresPolicy(resource = "order", action = "read")
    @Operation(operationId = "listPurchaseOrders", summary = "Lista las ordenes de compra del tenant (opcionalmente por orden de venta)",
            description = "Sin orderId devuelve todas las PO del tenant por fecha descendente; con orderId, las de esa orden de venta (SUPPLIER emitidas al asignar y CUSTOMER de referencia).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Ordenes de compra",
                    content = @Content(mediaType = JSON, array = @ArraySchema(schema = @Schema(implementation = PurchaseOrderResponse.class)))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED: orderId con formato invalido",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public List<PurchaseOrderResponse> list(@RequestParam(required = false) UUID orderId) {
        return purchaseOrderService.list(orderId);
    }

    @GetMapping("/{id}")
    @RequiresPolicy(resource = "order", action = "read")
    @Operation(operationId = "getPurchaseOrder", summary = "Consulta una orden de compra por id")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Orden de compra encontrada",
                    content = @Content(mediaType = JSON, schema = @Schema(implementation = PurchaseOrderResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED: id con formato invalido",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: la orden de compra no existe o no esta en el ambito del tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public PurchaseOrderResponse get(@PathVariable UUID id) {
        return purchaseOrderService.get(id);
    }
}
