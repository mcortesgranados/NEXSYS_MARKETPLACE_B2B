package com.nexsys.marketplace.catalog.api;

import com.nexsys.marketplace.catalog.app.AddBundleItemRequest;
import com.nexsys.marketplace.catalog.app.AddEquivalenceRequest;
import com.nexsys.marketplace.catalog.app.AddProductDocumentRequest;
import com.nexsys.marketplace.catalog.app.AddSkuRequest;
import com.nexsys.marketplace.catalog.app.BundleResponse;
import com.nexsys.marketplace.catalog.app.CreateBundleRequest;
import com.nexsys.marketplace.catalog.app.CreateProductRequest;
import com.nexsys.marketplace.catalog.app.ProductDocumentResponse;
import com.nexsys.marketplace.catalog.app.ProductEquivalenceResponse;
import com.nexsys.marketplace.catalog.app.ProductResponse;
import com.nexsys.marketplace.catalog.app.ProductPublicationService;
import com.nexsys.marketplace.catalog.app.ProductService;
import com.nexsys.marketplace.catalog.app.ProductSummaryResponse;
import com.nexsys.marketplace.catalog.app.SkuResponse;
import com.nexsys.marketplace.catalog.app.UpdateSkuRequest;
import com.nexsys.marketplace.catalog.domain.ProductStatus;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Productos, SKU, bundles, documentos y equivalencias (WF-10). Escrituras: {@code ADMIN} o
 * {@code SALES_MANAGER} y {@code catalog:write}; lecturas: {@code catalog:read}.
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Catalogo de productos", description = "Productos, SKU con atributos normalizados, bundles, documentos y equivalencias")
public class ProductController {

    private static final String PROBLEM = "application/problem+json";
    private static final String WRITE = "hasRole('ADMIN') or hasRole('SALES_MANAGER')";

    private final ProductService productService;
    private final ProductPublicationService publicationService;

    public ProductController(ProductService productService, ProductPublicationService publicationService) {
        this.productService = productService;
        this.publicationService = publicationService;
    }

    @PostMapping("/products")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "catalog", action = "write")
    @Operation(operationId = "createProduct", summary = "Crea un producto en DRAFT",
            description = "Exige catalogo del tenant, fabricante activo y (si viene) categoria del mismo catalogo. Deja audit_event ProductCreated.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Producto creado",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProductResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: catalogo o categoria inexistente en el tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ProductResponse createProduct(@Valid @RequestBody CreateProductRequest request) {
        return productService.createProduct(request, ActorId.current());
    }

    @GetMapping("/products")
    @RequiresPolicy(resource = "catalog", action = "read")
    @Operation(operationId = "listProducts", summary = "Lista los productos del tenant",
            description = "Filtros opcionales manufacturerId, categoryId y status; orden por nombre.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Productos",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProductSummaryResponse.class))),
            @ApiResponse(responseCode = "403", description = "NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public List<ProductSummaryResponse> listProducts(@RequestParam(required = false) UUID manufacturerId,
                                                     @RequestParam(required = false) UUID categoryId,
                                                     @RequestParam(required = false) ProductStatus status) {
        return productService.listProducts(manufacturerId, categoryId, status);
    }

    @GetMapping("/products/{id}")
    @RequiresPolicy(resource = "catalog", action = "read")
    @Operation(operationId = "getProduct", summary = "Detalle de un producto",
            description = "Producto con sus SKU (y atributos normalizados), bundles y documentos.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Producto",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProductResponse.class))),
            @ApiResponse(responseCode = "403", description = "NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ProductResponse getProduct(@PathVariable UUID id) {
        return productService.getProduct(id);
    }

    @PostMapping("/products/{id}/skus")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "catalog", action = "write")
    @Operation(operationId = "addSku", summary = "Agrega un SKU al producto",
            description = "Crea el SKU en ACTIVE. attributes es un mapa code -> valor cuyos codigos deben existir como atributos del catalogo del producto; se guardan normalizados en sku_attribute_value. Un SKU SUBSCRIPTION/TRIAL o de producto CLOUD sin termMonths es 422 SUBSCRIPTION_TERM_REQUIRED. Escribe SkuCreated en el outbox.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "SKU creado",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = SkuResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED: codigo, atributo desconocido o valor no normalizable",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: producto inexistente en el tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "CONFLICT: skuCode duplicado | ILLEGAL_STATE_TRANSITION: producto archivado",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "SUBSCRIPTION_TERM_REQUIRED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public SkuResponse addSku(@PathVariable UUID id, @Valid @RequestBody AddSkuRequest request) {
        return productService.addSku(id, request, ActorId.current());
    }

    @PutMapping("/skus/{id}")
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "catalog", action = "write")
    @Operation(operationId = "updateSku", summary = "Edita un SKU",
            description = "Cambia nombre, uom, categoria fiscal, licencia, plazo y atributos (attributes nulo conserva los actuales). Si version no coincide con la vigente responde 409 CONCURRENT_MODIFICATION. Escribe SkuUpdated en el outbox.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "SKU actualizado",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = SkuResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "CONCURRENT_MODIFICATION | ILLEGAL_STATE_TRANSITION",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "SUBSCRIPTION_TERM_REQUIRED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public SkuResponse updateSku(@PathVariable UUID id, @Valid @RequestBody UpdateSkuRequest request) {
        return productService.updateSku(id, request, ActorId.current());
    }

    @PostMapping("/skus/{id}/activate")
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "catalog", action = "write")
    @Operation(operationId = "activateSku", summary = "Activa un SKU INACTIVE",
            description = "Un SKU ARCHIVED no vuelve (409) y uno ya ACTIVE es 409. Deja audit_event SkuActivated.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "SKU ACTIVE",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = SkuResponse.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public SkuResponse activateSku(@PathVariable UUID id) {
        return productService.activateSku(id, ActorId.current());
    }

    @PostMapping("/skus/{id}/archive")
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "catalog", action = "write")
    @Operation(operationId = "archiveSku", summary = "Archiva un SKU",
            description = "Pasa el SKU a ARCHIVED. Si el producto esta PUBLISHED y era su ultimo SKU ACTIVE responde 409 ILLEGAL_STATE_TRANSITION. Deja audit_event SkuArchived.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "SKU ARCHIVED",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = SkuResponse.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public SkuResponse archiveSku(@PathVariable UUID id) {
        return productService.archiveSku(id, ActorId.current());
    }

    @PostMapping("/products/{id}/publish")
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "catalog", action = "write")
    @Operation(operationId = "publishProduct", summary = "Publica un producto en DRAFT",
            description = "Pasa el producto a PUBLISHED y escribe ProductPublished en el outbox. Exige al menos un SKU ACTIVE "
                    + "(si no, 409 PRODUCT_WITHOUT_ACTIVE_SKU) y que su categoria, si tiene, este ACTIVE "
                    + "(si no, 409 ILLEGAL_STATE_TRANSITION). Un producto ya publicado o archivado es 409 ILLEGAL_STATE_TRANSITION.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Producto PUBLISHED",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProductResponse.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: producto o categoria inexistente en el tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "PRODUCT_WITHOUT_ACTIVE_SKU | ILLEGAL_STATE_TRANSITION",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ProductResponse publishProduct(@PathVariable UUID id) {
        return publicationService.publish(id, ActorId.current());
    }

    @PostMapping("/products/{id}/archive")
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "catalog", action = "write")
    @Operation(operationId = "archiveProduct", summary = "Archiva un producto",
            description = "Pasa el producto a ARCHIVED y escribe ProductArchived en el outbox.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Producto ARCHIVED",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProductResponse.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "ILLEGAL_STATE_TRANSITION: ya archivado",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ProductResponse archiveProduct(@PathVariable UUID id) {
        return productService.archiveProduct(id, ActorId.current());
    }

    @PostMapping("/products/{id}/bundles")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "catalog", action = "write")
    @Operation(operationId = "createBundle", summary = "Crea un bundle del producto",
            description = "Crea un bundle (kit) del producto; el nombre es unico por producto. Deja audit_event BundleCreated.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Bundle creado",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = BundleResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "CONFLICT: nombre duplicado | ILLEGAL_STATE_TRANSITION: producto archivado",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public BundleResponse createBundle(@PathVariable UUID id, @Valid @RequestBody CreateBundleRequest request) {
        return productService.createBundle(id, request, ActorId.current());
    }

    @PostMapping("/bundles/{id}/items")
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "catalog", action = "write")
    @Operation(operationId = "addBundleItem", summary = "Agrega un SKU al bundle",
            description = "Agrega un SKU (de otro producto) con su cantidad. Un SKU del mismo producto o un ciclo transitivo entre bundles es 422 BUNDLE_CYCLE; un SKU repetido es 409 CONFLICT.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Bundle con la linea agregada",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = BundleResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: bundle o SKU inexistente en el tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "CONFLICT: SKU repetido | ILLEGAL_STATE_TRANSITION: SKU archivado",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "BUNDLE_CYCLE",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public BundleResponse addBundleItem(@PathVariable UUID id, @Valid @RequestBody AddBundleItemRequest request) {
        return productService.addBundleItem(id, request, ActorId.current());
    }

    @PostMapping("/products/{id}/documents")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "catalog", action = "write")
    @Operation(operationId = "addProductDocument", summary = "Agrega un documento al producto",
            description = "Registra una ficha tecnica, manual, politica o certificado con URL http(s), version y vigencia. Deja audit_event ProductDocumentAdded.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Documento agregado",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProductDocumentResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED: URL invalida o tipo invalido",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ProductDocumentResponse addDocument(@PathVariable UUID id,
                                               @Valid @RequestBody AddProductDocumentRequest request) {
        return productService.addDocument(id, request, ActorId.current());
    }

    @PostMapping("/skus/{id}/equivalences")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(WRITE)
    @RequiresPolicy(resource = "catalog", action = "write")
    @Operation(operationId = "addEquivalence", summary = "Declara una equivalencia entre SKU",
            description = "Relaciona el SKU con otro equivalente (ALTERNATIVE, UPGRADE, ACCESSORY). Un SKU no es equivalente de si mismo (400) y la relacion repetida es 409. Deja audit_event ProductEquivalenceAdded.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Equivalencia creada",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProductEquivalenceResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED: mismo SKU",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "FORBIDDEN | NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND: SKU o equivalente inexistente en el tenant",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "CONFLICT: equivalencia duplicada",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ProductEquivalenceResponse addEquivalence(@PathVariable UUID id,
                                                     @Valid @RequestBody AddEquivalenceRequest request) {
        return productService.addEquivalence(id, request, ActorId.current());
    }

    @GetMapping("/skus/{id}/equivalences")
    @RequiresPolicy(resource = "catalog", action = "read")
    @Operation(operationId = "listEquivalences", summary = "Lista las equivalencias del SKU",
            description = "Equivalencias declaradas para el SKU ordenadas por creacion.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Equivalencias",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProductEquivalenceResponse.class))),
            @ApiResponse(responseCode = "403", description = "NOT_AUTHORIZED",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "NOT_FOUND",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    public List<ProductEquivalenceResponse> listEquivalences(@PathVariable UUID id) {
        return productService.listEquivalences(id);
    }
}
