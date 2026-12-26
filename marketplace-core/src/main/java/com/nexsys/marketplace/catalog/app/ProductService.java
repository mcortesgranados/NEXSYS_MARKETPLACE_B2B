package com.nexsys.marketplace.catalog.app;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.catalog.domain.AttributeValueNormalizer;
import com.nexsys.marketplace.catalog.domain.Bundle;
import com.nexsys.marketplace.catalog.domain.BundleGraph;
import com.nexsys.marketplace.catalog.domain.BundleRepository;
import com.nexsys.marketplace.catalog.domain.Catalog;
import com.nexsys.marketplace.catalog.domain.CatalogRepository;
import com.nexsys.marketplace.catalog.domain.Category;
import com.nexsys.marketplace.catalog.domain.CategoryRepository;
import com.nexsys.marketplace.catalog.domain.ManufacturerQueryPort;
import com.nexsys.marketplace.catalog.domain.Product;
import com.nexsys.marketplace.catalog.domain.ProductAttribute;
import com.nexsys.marketplace.catalog.domain.ProductAttributeRepository;
import com.nexsys.marketplace.catalog.domain.ProductDocument;
import com.nexsys.marketplace.catalog.domain.ProductDocumentRepository;
import com.nexsys.marketplace.catalog.domain.ProductEquivalence;
import com.nexsys.marketplace.catalog.domain.ProductEquivalenceRepository;
import com.nexsys.marketplace.catalog.domain.ProductRepository;
import com.nexsys.marketplace.catalog.domain.ProductStatus;
import com.nexsys.marketplace.catalog.domain.Sku;
import com.nexsys.marketplace.catalog.domain.SkuAttributeValue;
import com.nexsys.marketplace.catalog.domain.SkuAttributeValueRepository;
import com.nexsys.marketplace.catalog.domain.SkuRepository;
import com.nexsys.marketplace.catalog.domain.SkuStatus;
import com.nexsys.marketplace.shared.audit.Audited;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.outbox.app.OutboxWriter;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import jakarta.persistence.OptimisticLockException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Productos, SKU, bundles, documentos y equivalencias (WF-10, etapa E3). El alta de producto exige un
 * catalogo del tenant, un fabricante activo y (opcional) una categoria del mismo catalogo; los SKU se
 * gestionan siempre a traves de su producto ({@link Product#addSku}, {@link Product#activateSku},
 * {@link Product#archiveSku}); los atributos del SKU se resuelven contra las definiciones de
 * {@code product_attribute} del catalogo del producto y se normalizan en {@code sku_attribute_value}.
 *
 * <p>Outbox: {@code SkuCreated}, {@code SkuUpdated} y {@code ProductArchived}. El resto de comandos deja
 * {@code audit_event} via {@link Audited}. La publicacion (DRAFT → PUBLISHED, {@code ProductPublished}) es
 * de WF-11; aqui {@link Product#publish()} solo se conserva y se prueba en dominio.</p>
 */
@Service
public class ProductService {

    private static final String PRODUCT_AGGREGATE = "Product";
    private static final String SKU_AGGREGATE = "Sku";
    private static final int EVENT_VERSION = 1;

    private final ProductRepository products;
    private final CatalogRepository catalogs;
    private final CategoryRepository categories;
    private final ProductAttributeRepository attributeDefinitions;
    private final SkuRepository skus;
    private final SkuAttributeValueRepository skuValues;
    private final BundleRepository bundles;
    private final ProductDocumentRepository documents;
    private final ProductEquivalenceRepository equivalences;
    private final ManufacturerQueryPort manufacturers;
    private final OutboxWriter outboxWriter;
    private final ObjectMapper objectMapper;

    public ProductService(ProductRepository products, CatalogRepository catalogs, CategoryRepository categories,
                          ProductAttributeRepository attributeDefinitions, SkuRepository skus,
                          SkuAttributeValueRepository skuValues, BundleRepository bundles,
                          ProductDocumentRepository documents, ProductEquivalenceRepository equivalences,
                          ManufacturerQueryPort manufacturers, OutboxWriter outboxWriter, ObjectMapper objectMapper) {
        this.products = products;
        this.catalogs = catalogs;
        this.categories = categories;
        this.attributeDefinitions = attributeDefinitions;
        this.skus = skus;
        this.skuValues = skuValues;
        this.bundles = bundles;
        this.documents = documents;
        this.equivalences = equivalences;
        this.manufacturers = manufacturers;
        this.outboxWriter = outboxWriter;
        this.objectMapper = objectMapper;
    }

    /** Alta de producto en {@code DRAFT}: catalogo del tenant, fabricante activo y categoria del catalogo. */
    @Transactional
    @Audited(action = "ProductCreated", resourceType = "Product")
    public ProductResponse createProduct(CreateProductRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Catalog catalog = catalogs.findById(tenantId, request.catalogId())
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Catalogo no encontrado"));
        if (!manufacturers.existsActive(request.manufacturerId())) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "El fabricante no existe o no esta activo: " + request.manufacturerId());
        }
        UUID categoryId = null;
        if (request.categoryId() != null) {
            Category category = categories.findById(tenantId, request.categoryId())
                    .filter(found -> found.getCatalogId().equals(catalog.getId()))
                    .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Categoria no encontrada en el catalogo"));
            categoryId = category.getId();
        }
        Product product = products.save(Product.create(tenantId, catalog.getId(), request.manufacturerId(), categoryId,
                request.type(), request.name(), request.description()));
        return toResponse(tenantId, product);
    }

    @Transactional(readOnly = true)
    public ProductResponse getProduct(UUID id) {
        UUID tenantId = TenantContextHolder.require();
        return toResponse(tenantId, requireProduct(tenantId, id));
    }

    @Transactional(readOnly = true)
    public List<ProductSummaryResponse> listProducts(UUID manufacturerId, UUID categoryId, ProductStatus status) {
        UUID tenantId = TenantContextHolder.require();
        return products.search(tenantId, manufacturerId, categoryId, status).stream()
                .map(ProductSummaryResponse::from)
                .toList();
    }

    /** Alta de SKU: los atributos se resuelven contra el catalogo y se normalizan para la busqueda. */
    @Transactional
    @Audited(action = "SkuCreated", resourceType = "Sku")
    public SkuResponse addSku(UUID productId, AddSkuRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Product product = requireProduct(tenantId, productId);
        String attributesJson = toJson(request.attributes());
        Sku sku = Sku.create(request.skuCode(), request.name(), request.uom(), request.taxCategory(),
                request.licenseType(), request.termMonths(), attributesJson);
        List<SkuAttributeValue> values = resolveAttributeValues(tenantId, product.getCatalogId(), sku.getId(),
                request.attributes());
        product.addSku(sku);
        products.save(product);
        if (!values.isEmpty()) {
            skuValues.saveAll(values);
        }
        outboxWriter.append(tenantId, SKU_AGGREGATE, sku.getId(), "SkuCreated", EVENT_VERSION, skuPayload(sku, product));
        return toSkuResponse(tenantId, product.getCatalogId(), sku);
    }

    /**
     * Edicion de SKU. Si {@code version} no coincide con la vigente es {@code 409 CONCURRENT_MODIFICATION}
     * (ademas del bloqueo optimista de JPA); con {@code attributes} nulo se conservan los atributos actuales.
     */
    @Transactional
    @Audited(action = "SkuUpdated", resourceType = "Sku")
    public SkuResponse updateSku(UUID skuId, UpdateSkuRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Product product = requireProductBySku(tenantId, skuId);
        Sku sku = product.requireSku(skuId);
        if (request.version() != null && request.version() != sku.getVersion()) {
            throw new DomainException(ErrorCode.CONCURRENT_MODIFICATION,
                    "El SKU fue modificado por otra solicitud (version vigente " + sku.getVersion() + ")");
        }
        boolean replaceAttributes = request.attributes() != null;
        String attributesJson = replaceAttributes ? toJson(request.attributes()) : sku.getAttributes();
        List<SkuAttributeValue> values = replaceAttributes
                ? resolveAttributeValues(tenantId, product.getCatalogId(), skuId, request.attributes())
                : List.of();
        try {
            product.updateSku(skuId, request.name(), request.uom(), request.taxCategory(), request.licenseType(),
                    request.termMonths(), attributesJson);
            products.save(product);
        } catch (OptimisticLockingFailureException | OptimisticLockException conflict) {
            throw new DomainException(ErrorCode.CONCURRENT_MODIFICATION,
                    "El SKU fue modificado por otra solicitud; reintente con la version vigente");
        }
        if (replaceAttributes) {
            skuValues.deleteBySkuId(tenantId, skuId);
            if (!values.isEmpty()) {
                skuValues.saveAll(values);
            }
        }
        outboxWriter.append(tenantId, SKU_AGGREGATE, skuId, "SkuUpdated", EVENT_VERSION, skuPayload(sku, product));
        return toSkuResponse(tenantId, product.getCatalogId(), sku);
    }

    @Transactional
    @Audited(action = "SkuActivated", resourceType = "Sku")
    public SkuResponse activateSku(UUID skuId, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Product product = requireProductBySku(tenantId, skuId);
        product.activateSku(skuId);
        products.save(product);
        return toSkuResponse(tenantId, product.getCatalogId(), product.requireSku(skuId));
    }

    @Transactional
    @Audited(action = "SkuArchived", resourceType = "Sku")
    public SkuResponse archiveSku(UUID skuId, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Product product = requireProductBySku(tenantId, skuId);
        product.archiveSku(skuId);
        products.save(product);
        return toSkuResponse(tenantId, product.getCatalogId(), product.requireSku(skuId));
    }

    @Transactional
    @Audited(action = "ProductArchived", resourceType = "Product")
    public ProductResponse archiveProduct(UUID productId, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Product product = requireProduct(tenantId, productId);
        product.archive();
        Product saved = products.save(product);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("productId", saved.getId().toString());
        payload.put("status", saved.getStatus().name());
        payload.put("skuCount", saved.getSkus().size());
        outboxWriter.append(tenantId, PRODUCT_AGGREGATE, saved.getId(), "ProductArchived", EVENT_VERSION, payload);
        return toResponse(tenantId, saved);
    }

    @Transactional
    @Audited(action = "BundleCreated", resourceType = "Bundle")
    public BundleResponse createBundle(UUID productId, CreateBundleRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Product product = requireProduct(tenantId, productId);
        if (product.getStatus() == ProductStatus.ARCHIVED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "No se pueden crear bundles de un producto archivado");
        }
        Bundle bundle = Bundle.create(tenantId, productId, request.name());
        boolean duplicated = bundles.findByProductId(tenantId, productId).stream()
                .anyMatch(existing -> existing.getName().equals(bundle.getName()));
        if (duplicated) {
            throw new DomainException(ErrorCode.CONFLICT, "Ya existe un bundle con ese nombre en el producto");
        }
        return BundleResponse.from(bundles.save(bundle));
    }

    /** Agrega un SKU al bundle; un ciclo directo o transitivo es {@code 422 BUNDLE_CYCLE}. */
    @Transactional
    @Audited(action = "BundleItemAdded", resourceType = "Bundle")
    public BundleResponse addBundleItem(UUID bundleId, AddBundleItemRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Bundle bundle = bundles.findById(tenantId, bundleId)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Bundle no encontrado"));
        Sku sku = skus.findById(tenantId, request.skuId())
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "SKU no encontrado"));
        if (sku.getStatus() == SkuStatus.ARCHIVED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Un SKU archivado no puede entrar en un bundle");
        }
        UUID skuProductId = sku.getProduct().getId();
        BundleGraph graph = BundleGraph.of(bundles.edges(tenantId));
        graph.assertCanContain(bundle.getProductId(), skuProductId);
        bundle.addItem(request.skuId(), skuProductId, request.quantity());
        return BundleResponse.from(bundles.save(bundle));
    }

    @Transactional
    @Audited(action = "ProductDocumentAdded", resourceType = "ProductDocument")
    public ProductDocumentResponse addDocument(UUID productId, AddProductDocumentRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        requireProduct(tenantId, productId);
        ProductDocument document = ProductDocument.create(tenantId, productId, request.type(), request.url(),
                request.version(), request.validFrom());
        return ProductDocumentResponse.from(documents.save(document));
    }

    @Transactional
    @Audited(action = "ProductEquivalenceAdded", resourceType = "ProductEquivalence")
    public ProductEquivalenceResponse addEquivalence(UUID skuId, AddEquivalenceRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        skus.findById(tenantId, skuId)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "SKU no encontrado"));
        skus.findById(tenantId, request.equivalentSkuId())
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "SKU equivalente no encontrado"));
        if (equivalences.exists(tenantId, skuId, request.equivalentSkuId(), request.type())) {
            throw new DomainException(ErrorCode.CONFLICT, "La equivalencia ya esta registrada");
        }
        ProductEquivalence equivalence = ProductEquivalence.create(tenantId, skuId, request.equivalentSkuId(),
                request.type());
        return ProductEquivalenceResponse.from(equivalences.save(equivalence));
    }

    @Transactional(readOnly = true)
    public List<ProductEquivalenceResponse> listEquivalences(UUID skuId) {
        UUID tenantId = TenantContextHolder.require();
        skus.findById(tenantId, skuId)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "SKU no encontrado"));
        return equivalences.findBySkuId(tenantId, skuId).stream().map(ProductEquivalenceResponse::from).toList();
    }

    private Product requireProduct(UUID tenantId, UUID productId) {
        return products.findById(productId)
                .filter(product -> product.getTenantId().equals(tenantId))
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Producto no encontrado"));
    }

    private Product requireProductBySku(UUID tenantId, UUID skuId) {
        return products.findBySkuId(tenantId, skuId)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "SKU no encontrado"));
    }

    private List<SkuAttributeValue> resolveAttributeValues(UUID tenantId, UUID catalogId, UUID skuId,
                                                           Map<String, Object> attributes) {
        if (attributes == null || attributes.isEmpty()) {
            return List.of();
        }
        List<SkuAttributeValue> values = new ArrayList<>();
        for (Map.Entry<String, Object> entry : attributes.entrySet()) {
            String code = entry.getKey() == null ? "" : entry.getKey().trim().toLowerCase(Locale.ROOT);
            ProductAttribute definition = attributeDefinitions.findByCode(tenantId, catalogId, code)
                    .orElseThrow(() -> new DomainException(ErrorCode.VALIDATION_FAILED,
                            "Atributo desconocido en el catalogo: " + entry.getKey()));
            String raw = scalarValue(definition.getCode(), entry.getValue());
            String normalized = AttributeValueNormalizer.normalize(definition.getType(), raw);
            values.add(SkuAttributeValue.create(tenantId, skuId, definition.getId(), raw, normalized));
        }
        return values;
    }

    private static String scalarValue(String code, Object value) {
        if (value == null) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El atributo " + code + " no puede ser nulo");
        }
        if (value instanceof String text) {
            return text;
        }
        if (value instanceof Number || value instanceof Boolean) {
            return value.toString();
        }
        throw new DomainException(ErrorCode.VALIDATION_FAILED,
                "El atributo " + code + " debe ser un valor escalar (texto, numero o booleano)");
    }

    private String toJson(Map<String, Object> attributes) {
        if (attributes == null || attributes.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(attributes);
        } catch (JsonProcessingException error) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "attributes no se puede serializar a JSON");
        }
    }

    private static Map<String, Object> skuPayload(Sku sku, Product product) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("skuId", sku.getId().toString());
        payload.put("productId", product.getId().toString());
        payload.put("skuCode", sku.getSkuCode());
        payload.put("name", sku.getName());
        payload.put("uom", sku.getUom());
        payload.put("licenseType", sku.getLicenseType() == null ? null : sku.getLicenseType().name());
        payload.put("termMonths", sku.getTermMonths());
        payload.put("status", sku.getStatus().name());
        return payload;
    }

    /** Mapeo compartido con {@code ProductPublicationService} (mismo paquete) para responder la publicacion. */
    ProductResponse toResponse(UUID tenantId, Product product) {
        Function<Sku, SkuResponse> mapper = sku -> toSkuResponse(tenantId, product.getCatalogId(), sku);
        List<SkuResponse> skuResponses = product.getSkus().stream().map(mapper).toList();
        List<BundleResponse> bundleResponses = bundles.findByProductId(tenantId, product.getId()).stream()
                .map(BundleResponse::from).toList();
        List<ProductDocumentResponse> documentResponses = documents.findByProductId(tenantId, product.getId()).stream()
                .map(ProductDocumentResponse::from).toList();
        return new ProductResponse(product.getId(), product.getCatalogId(), product.getManufacturerId(),
                product.getCategoryId(), product.getType().name(), product.getStatus().name(), product.getName(),
                product.getDescription(), product.getCreatedAt(), product.getUpdatedAt(), product.getPublishedAt(),
                product.getVersion(), skuResponses, bundleResponses, documentResponses);
    }

    private SkuResponse toSkuResponse(UUID tenantId, UUID catalogId, Sku sku) {
        Map<UUID, String> codes = attributeDefinitions.findByCatalog(tenantId, catalogId).stream()
                .collect(Collectors.toMap(ProductAttribute::getId, ProductAttribute::getCode));
        List<SkuAttributeValueResponse> values = sku.getId() == null ? List.of()
                : skuValues.findBySkuId(tenantId, sku.getId()).stream()
                .map(value -> new SkuAttributeValueResponse(value.getAttributeId(),
                        codes.get(value.getAttributeId()), value.getValue(), value.getNormalizedValue()))
                .toList();
        return new SkuResponse(sku.getId(), sku.getSkuCode(), sku.getName(), sku.getUom(), sku.getTaxCategory(),
                sku.getLicenseType() == null ? null : sku.getLicenseType().name(), sku.getTermMonths(),
                sku.getStatus().name(), readAttributes(sku.getAttributes()), sku.getVersion(), sku.getCreatedAt(),
                values);
    }

    private JsonNode readAttributes(String attributes) {
        if (attributes == null) {
            return null;
        }
        try {
            return objectMapper.readTree(attributes);
        } catch (JsonProcessingException error) {
            return null;
        }
    }
}
