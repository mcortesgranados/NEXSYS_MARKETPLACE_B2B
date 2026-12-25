-- V3: tenancy y Row Level Security (WF-04).
-- 1) tenant_id desnormalizado y backfilleado en las tablas hijas que no lo tenian (sku, price_list_item)
--    con FK compuesta al padre; 2) parent_id en tenant; 3) RLS ENABLE + FORCE + politica en todas las
--    tablas comerciales, incluida la propia tenant.
-- PostgreSQL 15+.

ALTER TABLE tenant
    ADD COLUMN parent_id uuid REFERENCES tenant (id);

-- Claves compuestas (tenant_id, id) que las FK hijas necesitan.
ALTER TABLE product
    ADD CONSTRAINT uk_product_tenant_id UNIQUE (tenant_id, id);

ALTER TABLE price_list
    ADD CONSTRAINT uk_price_list_tenant_id UNIQUE (tenant_id, id);

-- sku: hereda el tenant de su producto.
ALTER TABLE sku ADD COLUMN tenant_id uuid;

UPDATE sku s
SET tenant_id = p.tenant_id
FROM product p
WHERE p.id = s.product_id;

ALTER TABLE sku ALTER COLUMN tenant_id SET NOT NULL;

ALTER TABLE sku
    ADD CONSTRAINT fk_sku_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id),
    ADD CONSTRAINT uk_sku_tenant_id UNIQUE (tenant_id, id),
    ADD CONSTRAINT fk_sku_product_same_tenant FOREIGN KEY (tenant_id, product_id) REFERENCES product (tenant_id, id);

CREATE INDEX idx_sku_tenant ON sku (tenant_id);

-- price_list_item: hereda el tenant de su lista y no puede apuntar a un SKU de otro tenant.
ALTER TABLE price_list_item ADD COLUMN tenant_id uuid;

UPDATE price_list_item i
SET tenant_id = pl.tenant_id
FROM price_list pl
WHERE pl.id = i.price_list_id;

ALTER TABLE price_list_item ALTER COLUMN tenant_id SET NOT NULL;

ALTER TABLE price_list_item
    ADD CONSTRAINT fk_price_list_item_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id),
    ADD CONSTRAINT fk_price_list_item_price_list_same_tenant FOREIGN KEY (tenant_id, price_list_id) REFERENCES price_list (tenant_id, id),
    ADD CONSTRAINT fk_price_list_item_sku_same_tenant FOREIGN KEY (tenant_id, sku_id) REFERENCES sku (tenant_id, id);

CREATE INDEX idx_price_list_item_tenant ON price_list_item (tenant_id);

-- Row Level Security: la base no devuelve ni acepta filas de otro tenant.
ALTER TABLE tenant ENABLE ROW LEVEL SECURITY;
ALTER TABLE tenant FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON tenant
    USING (id = app_tenant_id())
    WITH CHECK (id = app_tenant_id());

ALTER TABLE partner ENABLE ROW LEVEL SECURITY;
ALTER TABLE partner FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON partner
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE product ENABLE ROW LEVEL SECURITY;
ALTER TABLE product FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON product
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE sku ENABLE ROW LEVEL SECURITY;
ALTER TABLE sku FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON sku
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE price_list ENABLE ROW LEVEL SECURITY;
ALTER TABLE price_list FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON price_list
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE price_list_item ENABLE ROW LEVEL SECURITY;
ALTER TABLE price_list_item FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON price_list_item
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE audit_event ENABLE ROW LEVEL SECURITY;
ALTER TABLE audit_event FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON audit_event
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE outbox_event ENABLE ROW LEVEL SECURITY;
ALTER TABLE outbox_event FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON outbox_event
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE idempotency_record ENABLE ROW LEVEL SECURITY;
ALTER TABLE idempotency_record FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON idempotency_record
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE inbox_message ENABLE ROW LEVEL SECURITY;
ALTER TABLE inbox_message FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON inbox_message
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());
