-- V4_1: red comercial, parte 2 - proveedores, productos de proveedor y ordenes a proveedor (WF-06, E2).
-- V4 ya estaba aplicada (parte 1, WF-05), por eso la parte 2 es una migracion nueva.
-- RLS ENABLE + FORCE + tenant_isolation en las tres tablas. El costo (unit_cost) es informacion
-- interna: el reseller solo ve SupplierPublicView (el repositorio no lo proyecta en esa vista).
-- TODO(WF-10): supplier_product.sku_id queda nullable y sin FK hasta que E3 cree el catalogo.

CREATE TABLE supplier (
    id             uuid PRIMARY KEY,
    tenant_id      uuid NOT NULL REFERENCES tenant (id),
    code           varchar(32)  NOT NULL,
    legal_name     varchar(200) NOT NULL,
    type           varchar(16)  NOT NULL,
    status         varchar(16)  NOT NULL,
    country        varchar(2),
    tax_id         varchar(32),
    created_at     timestamptz  NOT NULL DEFAULT now(),
    deactivated_at timestamptz,
    version        bigint       NOT NULL DEFAULT 0,
    CONSTRAINT uk_supplier_tenant_code UNIQUE (tenant_id, code),
    CONSTRAINT uk_supplier_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT chk_supplier_type CHECK (type IN ('MANUFACTURER', 'DISTRIBUTOR', 'LOGISTICS', 'SERVICE')),
    CONSTRAINT chk_supplier_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

CREATE INDEX idx_supplier_tenant_status ON supplier (tenant_id, status);

CREATE TABLE supplier_product (
    id               uuid PRIMARY KEY,
    tenant_id        uuid NOT NULL REFERENCES tenant (id),
    supplier_id      uuid NOT NULL,
    sku_id           uuid,
    supplier_sku     varchar(64)   NOT NULL,
    name             varchar(200)  NOT NULL,
    unit_cost        numeric(19, 4) NOT NULL,
    currency         varchar(3)    NOT NULL,
    lead_time_days   integer       NOT NULL,
    minimum_quantity integer       NOT NULL,
    status           varchar(16)   NOT NULL,
    created_at       timestamptz   NOT NULL DEFAULT now(),
    version          bigint        NOT NULL DEFAULT 0,
    CONSTRAINT fk_supplier_product_supplier FOREIGN KEY (tenant_id, supplier_id) REFERENCES supplier (tenant_id, id),
    CONSTRAINT uk_supplier_product_sku UNIQUE (tenant_id, supplier_id, supplier_sku),
    CONSTRAINT chk_supplier_product_status CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT chk_supplier_product_cost CHECK (unit_cost >= 0),
    CONSTRAINT chk_supplier_product_lead_time CHECK (lead_time_days >= 0),
    CONSTRAINT chk_supplier_product_min_qty CHECK (minimum_quantity > 0),
    CONSTRAINT chk_supplier_product_currency CHECK (char_length(currency) = 3)
);

CREATE INDEX idx_supplier_product_supplier ON supplier_product (tenant_id, supplier_id, status);

CREATE TABLE supplier_purchase_order (
    id                 uuid PRIMARY KEY,
    tenant_id          uuid NOT NULL REFERENCES tenant (id),
    supplier_id        uuid NOT NULL,
    order_id           uuid,
    status             varchar(16)   NOT NULL,
    currency           varchar(3)    NOT NULL,
    total              numeric(19, 4) NOT NULL,
    requested_date     date,
    external_ref       varchar(64),
    created_at         timestamptz   NOT NULL DEFAULT now(),
    created_by         uuid,
    version            bigint        NOT NULL DEFAULT 0,
    CONSTRAINT uk_supplier_purchase_order_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT fk_supplier_purchase_order_supplier FOREIGN KEY (tenant_id, supplier_id) REFERENCES supplier (tenant_id, id),
    CONSTRAINT chk_supplier_purchase_order_status CHECK (status IN ('DRAFT', 'PLACED', 'CANCELLED')),
    CONSTRAINT chk_supplier_purchase_order_total CHECK (total >= 0),
    CONSTRAINT chk_supplier_purchase_order_currency CHECK (char_length(currency) = 3)
);

CREATE INDEX idx_supplier_purchase_order_supplier ON supplier_purchase_order (tenant_id, supplier_id, status);

ALTER TABLE supplier ENABLE ROW LEVEL SECURITY;
ALTER TABLE supplier FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON supplier
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE supplier_product ENABLE ROW LEVEL SECURITY;
ALTER TABLE supplier_product FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON supplier_product
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE supplier_purchase_order ENABLE ROW LEVEL SECURITY;
ALTER TABLE supplier_purchase_order FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON supplier_purchase_order
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());
