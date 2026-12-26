package com.nexsys.marketplace.network.api;

import com.nexsys.marketplace.network.app.AddSupplierProductRequest;
import com.nexsys.marketplace.network.app.CreateSupplierPurchaseOrderRequest;
import com.nexsys.marketplace.network.app.RegisterSupplierRequest;
import com.nexsys.marketplace.network.app.SupplierCatalogService;
import com.nexsys.marketplace.network.app.SupplierProductResponse;
import com.nexsys.marketplace.network.app.SupplierPublicView;
import com.nexsys.marketplace.network.app.SupplierPurchaseOrderResponse;
import com.nexsys.marketplace.network.app.SupplierResponse;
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

import java.util.List;
import java.util.UUID;

/**
 * Red comercial, proveedores (WF-06). {@code GET /api/v1/suppliers} es la vista que consume el reseller
 * ({@link SupplierPublicView}: sin {@code unitCost}, {@code supplierSku} ni {@code leadTimeDays}); el
 * catalogo con costos y las escrituras exigen {@code ADMIN} o {@code SALES_MANAGER} y
 * {@code supplier:write}.
 */
@RestController
@RequestMapping("/api/v1/suppliers")
@Tag(name = "Red comercial", description = "Proveedores, productos de proveedor y ordenes a proveedor")
public class SupplierController {

    private static final String PROBLEM = "application/problem+json";
    private static final String WRITE = "hasRole('ADMIN') or hasRole('SALES_MANAGER')";

    private final SupplierCatalogService supplierCatalogService;

    public SupplierController(SupplierCatalogService supplierCatalogService) {
        this.supplierCatalogService = supplierCatalogService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "supplier", action = "write")
    @Operation(operationId = "registerSupplier", summary = "Registra un proveedor del tenant",
            description = "Alta del proveedor (code unico por tenant, tipo MANUFACTURER/DISTRIBUTOR/LOGISTICS/SERVICE, pais y taxId opcionales). Deja audit_event SupplierRegistered.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Proveedor registrado",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = SupplierResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "CONFLICT: codigo de proveedor duplicado",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public SupplierResponse register(@Valid @RequestBody RegisterSupplierRequest request) {
        return supplierCatalogService.register(request, ActorId.current());
    }

    @GetMapping
    @RequiresPolicy(resource = "supplier", action = "read")
    @Operation(operationId = "listSuppliers", summary = "Lista los proveedores en la vista del reseller",
            description = "Proyeccion publica: identidad del proveedor y catalogo con nombre y estado, SIN unitCost, supplierSku ni leadTimeDays.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Proveedores en vista publica",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = SupplierPublicView.class))),
            @ApiResponse(responseCode = "403", description = "NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public List<SupplierPublicView> list() {
        return supplierCatalogService.listPublic();
    }

    @GetMapping("/{id}/products")
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "supplier", action = "write")
    @Operation(operationId = "listSupplierProducts", summary = "Lista el catalogo de un proveedor con costos",
            description = "Vista interna (incluye unitCost, supplierSku y leadTimeDays); solo ADMIN o SALES_MANAGER.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Productos del proveedor con costo",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = SupplierProductResponse.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: proveedor inexistente en el tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public List<SupplierProductResponse> listProducts(@PathVariable UUID id) {
        return supplierCatalogService.listProducts(id);
    }

    @PostMapping("/{id}/products")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "supplier", action = "write")
    @Operation(operationId = "addSupplierProduct", summary = "Añade un producto al catalogo de un proveedor",
            description = "Producto con supplierSku, name, unitCost, currency, leadTimeDays y minimumQuantity. 409 SUPPLIER_INACTIVE si el proveedor esta inactivo; 409 CONFLICT si el SKU ya existe. Deja audit_event SupplierProductAdded.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Producto añadido",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = SupplierProductResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: proveedor inexistente en el tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "CONFLICT: SKU duplicado | SUPPLIER_INACTIVE: proveedor inactivo",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public SupplierProductResponse addProduct(@PathVariable UUID id,
                                              @Valid @RequestBody AddSupplierProductRequest request) {
        return supplierCatalogService.addProduct(id, request, ActorId.current());
    }

    @PostMapping("/{id}/deactivate")
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "supplier", action = "write")
    @Operation(operationId = "deactivateSupplier", summary = "Desactiva un proveedor",
            description = "Pasa el proveedor a INACTIVE, escribe SupplierDeactivated en el outbox y deja audit_event SupplierDeactivated. 409 ILLEGAL_STATE_TRANSITION si ya estaba inactivo.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Proveedor desactivado",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = SupplierResponse.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION: ya estaba inactivo",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public SupplierResponse deactivate(@PathVariable UUID id) {
        return supplierCatalogService.deactivate(id, ActorId.current());
    }

    @PostMapping("/{id}/purchase-orders")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "supplier", action = "write")
    @Operation(operationId = "createSupplierPurchaseOrder", summary = "Crea una orden a proveedor en DRAFT",
            description = "Orden de compra a proveedor (distinta de la orden de venta). 409 SUPPLIER_INACTIVE si el proveedor esta inactivo.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Orden a proveedor creada",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = SupplierPurchaseOrderResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: proveedor inexistente en el tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "SUPPLIER_INACTIVE: el proveedor esta inactivo",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public SupplierPurchaseOrderResponse createPurchaseOrder(@PathVariable UUID id,
                                                             @Valid @RequestBody CreateSupplierPurchaseOrderRequest request) {
        return supplierCatalogService.createPurchaseOrder(id, request, ActorId.current());
    }
}
