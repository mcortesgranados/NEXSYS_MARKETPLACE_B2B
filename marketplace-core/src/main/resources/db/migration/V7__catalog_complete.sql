-- V7: catalogo, categorias y atributos (WF-09, etapa E3, parte 1). La parte 2 (producto y SKU) va en V7_1 (WF-10).
-- 1) catalog: catalogo por tenant con moneda y locale por defecto.
-- 2) category: arbol por catalogo con path materializado ("portatiles/laptops"); sin ciclos (lo impide el
--    dominio con 422 CATEGORY_CYCLE y la base con parent_id <> id y la FK compuesta al padre del mismo catalogo).
-- 3) product_attribute: definiciones de atributo por catalogo (code, name, type, unit, filterable); las
--    consumen los valores por SKU de WF-10 (sku_attribute_value.attribute_id) y la busqueda de WF-11.
-- 4) product.catalog_id: nullable -> backfill -> NOT NULL con FK compuesta a catalog (tenant_id, id).
-- RLS ENABLE + FORCE + tenant_isolation en las tres tablas nuevas (product ya la tiene de V3).

CREATE TABLE catalog (
    id               uuid PRIMARY KEY,
    tenant_id        uuid NOT NULL REFERENCES tenant (id),
    name             varchar(160) NOT NULL,
    status           varchar(16)  NOT NULL DEFAULT 'ACTIVE',
    default_currency varchar(3)   NOT NULL,
    default_locale   varchar(16)  NOT NULL DEFAULT 'es-CO',
    created_at       timestamptz  NOT NULL DEFAULT now(),
    version          bigint       NOT NULL DEFAULT 0,
    CONSTRAINT uk_catalog_tenant_name UNIQUE (tenant_id, name),
    CONSTRAINT uk_catalog_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT chk_catalog_status CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT chk_catalog_currency CHECK (char_length(default_currency) = 3)
);

CREATE TABLE category (
    id         uuid PRIMARY KEY,
    tenant_id  uuid NOT NULL REFERENCES tenant (id),
    catalog_id uuid NOT NULL,
    parent_id  uuid,
    name       varchar(160) NOT NULL,
    path       varchar(512) NOT NULL,
    status     varchar(16)  NOT NULL DEFAULT 'ACTIVE',
    created_at timestamptz  NOT NULL DEFAULT now(),
    version    bigint       NOT NULL DEFAULT 0,
    CONSTRAINT fk_category_catalog FOREIGN KEY (tenant_id, catalog_id) REFERENCES catalog (tenant_id, id),
    CONSTRAINT uk_category_tenant_catalog_id UNIQUE (tenant_id, catalog_id, id),
    CONSTRAINT uk_category_path UNIQUE (tenant_id, catalog_id, path),
    CONSTRAINT chk_category_status CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT chk_category_path CHECK (char_length(path) > 0),
    CONSTRAINT chk_category_not_own_parent CHECK (parent_id IS NULL OR parent_id <> id)
);

ALTER TABLE category ADD CONSTRAINT fk_category_parent
    FOREIGN KEY (tenant_id, catalog_id, parent_id) REFERENCES category (tenant_id, catalog_id, id);

CREATE INDEX idx_category_catalog_path ON category (tenant_id, catalog_id, path);
CREATE INDEX idx_category_parent ON category (tenant_id, catalog_id, parent_id);

CREATE TABLE product_attribute (
    id         uuid PRIMARY KEY,
    tenant_id  uuid NOT NULL REFERENCES tenant (id),
    catalog_id uuid NOT NULL,
    code       varchar(64)  NOT NULL,
    name       varchar(160) NOT NULL,
    type       varchar(16)  NOT NULL,
    unit       varchar(32),
    filterable boolean      NOT NULL DEFAULT false,
    created_at timestamptz  NOT NULL DEFAULT now(),
    version    bigint       NOT NULL DEFAULT 0,
    CONSTRAINT fk_product_attribute_catalog FOREIGN KEY (tenant_id, catalog_id) REFERENCES catalog (tenant_id, id),
    CONSTRAINT uk_product_attribute_code UNIQUE (tenant_id, catalog_id, code),
    CONSTRAINT chk_product_attribute_type CHECK (type IN ('TEXT', 'NUMBER', 'BOOLEAN', 'ENUM')),
    CONSTRAINT chk_product_attribute_code CHECK (code ~ '^[a-z][a-z0-9_]{1,63}$')
);

CREATE INDEX idx_product_attribute_catalog ON product_attribute (tenant_id, catalog_id, filterable);

-- product.catalog_id: expand (nullable), backfill y NOT NULL. Hoy no existe ruta de escritura de productos
-- (WF-10), asi que el backfill es un no-op sobre una base vacia; si hubiera filas sin catalogo, el NOT NULL
-- falla a proposito para no inventar un catalogo.
ALTER TABLE product ADD COLUMN catalog_id uuid;

UPDATE product p SET catalog_id = (
    SELECT c.id FROM catalog c WHERE c.tenant_id = p.tenant_id ORDER BY c.created_at, c.id LIMIT 1
) WHERE p.catalog_id IS NULL;

ALTER TABLE product ALTER COLUMN catalog_id SET NOT NULL;
ALTER TABLE product ADD CONSTRAINT fk_product_catalog
    FOREIGN KEY (tenant_id, catalog_id) REFERENCES catalog (tenant_id, id);

ALTER TABLE catalog ENABLE ROW LEVEL SECURITY;
ALTER TABLE catalog FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON catalog
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE category ENABLE ROW LEVEL SECURITY;
ALTER TABLE category FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON category
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE product_attribute ENABLE ROW LEVEL SECURITY;
ALTER TABLE product_attribute FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON product_attribute
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());
