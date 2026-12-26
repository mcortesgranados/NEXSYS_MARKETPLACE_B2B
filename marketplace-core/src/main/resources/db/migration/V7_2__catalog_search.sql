-- V7_2: publicacion y busqueda del catalogo (WF-11, etapa E3, parte 3 de V7).
-- 1) product.search_text: texto normalizado (minusculas, sin acentos, solo [a-z0-9] y espacios) con el nombre del
--    producto, los nombres de sus SKU no archivados y sus atributos. Lo mantiene el dominio (SearchText en
--    Product) y lo consume la busqueda por q con LIKE '%token%' sobre indice GIN trigram.
-- 2) Backfill de las filas existentes con translate() (no exige la extension unaccent): aproximacion equivalente
--    a SearchText.normalize para lo que ya esta en la base; la siguiente escritura del producto lo recalcula en Java.
-- 3) Indices de apoyo: trigram sobre search_text y filtros por fabricante/categoria/estado.

ALTER TABLE product ADD COLUMN search_text varchar(1000) NOT NULL DEFAULT '';

UPDATE product p
   SET search_text = left(trim(regexp_replace(
           lower(translate(
               p.name
               || ' ' || coalesce((select string_agg(s.name, ' ' order by s.created_at)
                                     from sku s where s.product_id = p.id and s.status <> 'ARCHIVED'), '')
               || ' ' || coalesce((select string_agg(s.attributes::text, ' ')
                                     from sku s where s.product_id = p.id and s.status <> 'ARCHIVED'), ''),
               'áéíóúüñÁÉÍÓÚÜÑ', 'aeiouunAEIOUUN')),
           '[^a-z0-9]+', ' ', 'g')), 1000);

ALTER TABLE product ADD CONSTRAINT chk_product_search_text_len CHECK (char_length(search_text) <= 1000);

CREATE INDEX idx_product_search_text_trgm ON product USING gin (search_text gin_trgm_ops);
CREATE INDEX idx_product_tenant_manufacturer ON product (tenant_id, manufacturer_id, status);
CREATE INDEX idx_product_tenant_category ON product (tenant_id, category_id, status);
CREATE INDEX idx_sku_tenant_product_status ON sku (tenant_id, product_id, status);
