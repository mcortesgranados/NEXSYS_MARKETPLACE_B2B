-- V7_1: producto, SKU y variantes (WF-10, etapa E3, parte 2 de V7).
-- 1) product: published_at y updated_at (category_id y description ya existen en V1; catalog_id lo puso V7).
-- 2) sku: uom, tax_category, license_type y attributes jsonb; sku_code unico por tenant (antes era global).
-- 3) sku_attribute_value: valor y valor normalizado por SKU y atributo del catalogo (lo consume la busqueda
--    de WF-11), con indice GIN trigram sobre normalized_value.
-- 4) bundle y bundle_item: kits de un producto compuestos por SKUs de otros productos; los ciclos los impide
--    el dominio con 422 BUNDLE_CYCLE.
-- 5) product_document (DATASHEET, MANUAL, POLICY, CERTIFICATE) y product_equivalence (ALTERNATIVE, UPGRADE,
--    ACCESSORY).
-- RLS ENABLE + FORCE + tenant_isolation en las cinco tablas nuevas (product y sku ya la tienen de V3).

ALTER TABLE product ADD COLUMN published_at timestamptz;
ALTER TABLE product ADD COLUMN updated_at timestamptz NOT NULL DEFAULT now();

ALTER TABLE sku ADD COLUMN uom varchar(16) NOT NULL DEFAULT 'UNIT';
ALTER TABLE sku ADD COLUMN tax_category varchar(32);
ALTER TABLE sku ADD COLUMN license_type varchar(16);
ALTER TABLE sku ADD COLUMN attributes jsonb;
ALTER TABLE sku ADD CONSTRAINT chk_sku_license_type
    CHECK (license_type IS NULL OR license_type IN ('PERPETUAL', 'SUBSCRIPTION', 'TRIAL'));
ALTER TABLE sku ADD CONSTRAINT chk_sku_uom CHECK (char_length(uom) > 0);

-- sku_code era unico de forma global; con tenant_id en V3 la unicidad correcta es por tenant.
ALTER TABLE sku DROP CONSTRAINT IF EXISTS sku_sku_code_key;
ALTER TABLE sku ADD CONSTRAINT uk_sku_tenant_code UNIQUE (tenant_id, sku_code);

ALTER TABLE product_attribute ADD CONSTRAINT uk_product_attribute_tenant_id UNIQUE (tenant_id, id);

CREATE EXTENSION IF NOT EXISTS pg_trgm;

CREATE TABLE sku_attribute_value (
    id               uuid PRIMARY KEY,
    tenant_id        uuid NOT NULL REFERENCES tenant (id),
    sku_id           uuid NOT NULL,
    attribute_id     uuid NOT NULL,
    raw_value        varchar(200) NOT NULL,
    normalized_value varchar(200) NOT NULL,
    created_at       timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT fk_sku_attribute_value_sku FOREIGN KEY (tenant_id, sku_id) REFERENCES sku (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_sku_attribute_value_attribute FOREIGN KEY (tenant_id, attribute_id) REFERENCES product_attribute (tenant_id, id),
    CONSTRAINT uk_sku_attribute_value UNIQUE (tenant_id, sku_id, attribute_id),
    CONSTRAINT chk_sku_attribute_value_normalized CHECK (char_length(normalized_value) > 0)
);

CREATE INDEX idx_sku_attribute_value_lookup ON sku_attribute_value (tenant_id, attribute_id, normalized_value);
CREATE INDEX idx_sku_attribute_value_normalized_trgm ON sku_attribute_value USING gin (normalized_value gin_trgm_ops);

CREATE TABLE bundle (
    id         uuid PRIMARY KEY,
    tenant_id  uuid NOT NULL REFERENCES tenant (id),
    product_id uuid NOT NULL,
    name       varchar(160) NOT NULL,
    status     varchar(16)  NOT NULL DEFAULT 'ACTIVE',
    created_at timestamptz  NOT NULL DEFAULT now(),
    version    bigint       NOT NULL DEFAULT 0,
    CONSTRAINT fk_bundle_product FOREIGN KEY (tenant_id, product_id) REFERENCES product (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT uk_bundle_product_name UNIQUE (tenant_id, product_id, name),
    CONSTRAINT uk_bundle_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT chk_bundle_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

CREATE INDEX idx_bundle_product ON bundle (tenant_id, product_id);

CREATE TABLE bundle_item (
    id         uuid PRIMARY KEY,
    tenant_id  uuid NOT NULL REFERENCES tenant (id),
    bundle_id  uuid NOT NULL,
    sku_id     uuid NOT NULL,
    quantity   integer NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT fk_bundle_item_bundle FOREIGN KEY (tenant_id, bundle_id) REFERENCES bundle (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_bundle_item_sku FOREIGN KEY (tenant_id, sku_id) REFERENCES sku (tenant_id, id),
    CONSTRAINT uk_bundle_item UNIQUE (tenant_id, bundle_id, sku_id),
    CONSTRAINT chk_bundle_item_quantity CHECK (quantity > 0)
);

CREATE INDEX idx_bundle_item_bundle ON bundle_item (tenant_id, bundle_id);

CREATE TABLE product_document (
    id         uuid PRIMARY KEY,
    tenant_id  uuid NOT NULL REFERENCES tenant (id),
    product_id uuid NOT NULL,
    type       varchar(16)  NOT NULL,
    url        varchar(500) NOT NULL,
    version    varchar(32),
    valid_from date,
    created_at timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT fk_product_document_product FOREIGN KEY (tenant_id, product_id) REFERENCES product (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT chk_product_document_type CHECK (type IN ('DATASHEET', 'MANUAL', 'POLICY', 'CERTIFICATE'))
);

CREATE INDEX idx_product_document_product ON product_document (tenant_id, product_id, type);

CREATE TABLE product_equivalence (
    id                uuid PRIMARY KEY,
    tenant_id         uuid NOT NULL REFERENCES tenant (id),
    sku_id            uuid NOT NULL,
    equivalent_sku_id uuid NOT NULL,
    type              varchar(16) NOT NULL,
    created_at        timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT fk_product_equivalence_sku FOREIGN KEY (tenant_id, sku_id) REFERENCES sku (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_product_equivalence_equivalent FOREIGN KEY (tenant_id, equivalent_sku_id) REFERENCES sku (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT uk_product_equivalence UNIQUE (tenant_id, sku_id, equivalent_sku_id, type),
    CONSTRAINT chk_product_equivalence_type CHECK (type IN ('ALTERNATIVE', 'UPGRADE', 'ACCESSORY')),
    CONSTRAINT chk_product_equivalence_not_self CHECK (sku_id <> equivalent_sku_id)
);

ALTER TABLE sku_attribute_value ENABLE ROW LEVEL SECURITY;
ALTER TABLE sku_attribute_value FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON sku_attribute_value
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE bundle ENABLE ROW LEVEL SECURITY;
ALTER TABLE bundle FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON bundle
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE bundle_item ENABLE ROW LEVEL SECURITY;
ALTER TABLE bundle_item FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON bundle_item
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE product_document ENABLE ROW LEVEL SECURITY;
ALTER TABLE product_document FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON product_document
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE product_equivalence ENABLE ROW LEVEL SECURITY;
ALTER TABLE product_equivalence FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON product_equivalence
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());
