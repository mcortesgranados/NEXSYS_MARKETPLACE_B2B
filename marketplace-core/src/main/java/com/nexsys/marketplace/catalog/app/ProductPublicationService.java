package com.nexsys.marketplace.catalog.app;

import com.nexsys.marketplace.catalog.domain.Category;
import com.nexsys.marketplace.catalog.domain.CategoryRepository;
import com.nexsys.marketplace.catalog.domain.Product;
import com.nexsys.marketplace.catalog.domain.ProductRepository;
import com.nexsys.marketplace.catalog.domain.SkuStatus;
import com.nexsys.marketplace.shared.audit.Audited;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.outbox.app.OutboxWriter;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Publicacion de productos (WF-11, etapa E3): {@code DRAFT → PUBLISHED} con el evento {@code ProductPublished}
 * en el outbox y {@code audit_event} {@code ProductPublished}. Antes de publicar se comprueban dos cosas:
 *
 * <ul>
 *   <li>La categoria del producto (si tiene una) acepta productos publicados:
 *       {@link Category#acceptsPublishedProducts()} exige que este {@code ACTIVE}; una categoria
 *       {@code INACTIVE} o de otro catalogo es {@code 409 ILLEGAL_STATE_TRANSITION}. Un producto sin
 *       categoria se puede publicar (la categoria es opcional desde WF-10).</li>
 *   <li>El producto tiene al menos un SKU {@code ACTIVE}: {@link Product#publish()} lanza
 *       {@code 409 PRODUCT_WITHOUT_ACTIVE_SKU}; un producto ya publicado o archivado es
 *       {@code 409 ILLEGAL_STATE_TRANSITION}.</li>
 * </ul>
 *
 * <p>Al publicar se recalcula {@code product.search_text} (lo hace {@link Product#publish()}), de modo que
 * la busqueda de {@code GET /api/v1/catalog/search} ya ve el producto.</p>
 */
@Service
public class ProductPublicationService {

    private static final String PRODUCT_AGGREGATE = "Product";
    private static final int EVENT_VERSION = 1;

    private final ProductRepository products;
    private final CategoryRepository categories;
    private final ProductService productService;
    private final OutboxWriter outboxWriter;

    public ProductPublicationService(ProductRepository products, CategoryRepository categories,
                                     ProductService productService, OutboxWriter outboxWriter) {
        this.products = products;
        this.categories = categories;
        this.productService = productService;
        this.outboxWriter = outboxWriter;
    }

    @Transactional
    @Audited(action = "ProductPublished", resourceType = "Product")
    public ProductResponse publish(UUID productId, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Product product = products.findById(productId)
                .filter(found -> found.getTenantId().equals(tenantId))
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Producto no encontrado"));
        if (product.getCategoryId() != null) {
            Category category = categories.findById(tenantId, product.getCategoryId())
                    .filter(found -> found.getCatalogId().equals(product.getCatalogId()))
                    .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND,
                            "Categoria no encontrada en el catalogo del producto"));
            if (!category.acceptsPublishedProducts()) {
                throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                        "La categoria " + category.getPath() + " esta INACTIVE y no acepta productos publicados");
            }
        }
        product.publish();
        Product saved = products.save(product);
        outboxWriter.append(tenantId, PRODUCT_AGGREGATE, saved.getId(), "ProductPublished", EVENT_VERSION,
                payload(saved));
        return productService.toResponse(tenantId, saved);
    }

    private static Map<String, Object> payload(Product product) {
        long activeSkus = product.getSkus().stream().filter(sku -> sku.getStatus() == SkuStatus.ACTIVE).count();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("productId", product.getId().toString());
        payload.put("catalogId", product.getCatalogId().toString());
        payload.put("manufacturerId", product.getManufacturerId().toString());
        payload.put("categoryId", product.getCategoryId() == null ? null : product.getCategoryId().toString());
        payload.put("name", product.getName());
        payload.put("status", product.getStatus().name());
        Instant publishedAt = product.getPublishedAt();
        payload.put("publishedAt", publishedAt == null ? null : publishedAt.toString());
        payload.put("skuCount", product.getSkus().size());
        payload.put("activeSkuCount", activeSkus);
        payload.put("skuIds", product.getSkus().stream()
                .filter(sku -> sku.getStatus() == SkuStatus.ACTIVE)
                .map(sku -> sku.getId().toString())
                .toList());
        return payload;
    }
}
