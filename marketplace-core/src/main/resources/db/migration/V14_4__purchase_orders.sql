-- V14_4: ordenes de compra (WF-28): purchase_order + purchase_order_line.
-- Dos tipos: CUSTOMER (documento de referencia del cliente; NO reemplaza la orden interna ni altera sus
-- totales) y SUPPLIER (orden de compra al proveedor que agrupa lineas de una orden de venta por
-- proveedor). po_number es unico por tenant. supplier_purchase_order de V4_1 (WF-06, registro manual)
-- queda como esta: no se duplica ni se alimenta desde aqui.
-- PostgreSQL 15+.

CREATE TABLE purchase_order (
    id            uuid PRIMARY KEY,
    tenant_id     uuid           NOT NULL REFERENCES tenant (id),
    po_number     varchar(32)    NOT NULL,
    type          varchar(16)    NOT NULL,
    partner_id    uuid,
    supplier_id   uuid,
    order_id      uuid,
    external_ref  varchar(64),
    status        varchar(16)    NOT NULL,
    currency      varchar(3)     NOT NULL,
    total         numeric(19, 4) NOT NULL DEFAULT 0,
    created_at    timestamptz    NOT NULL,
    created_by    uuid,
    version       bigint         NOT NULL DEFAULT 0,
    CONSTRAINT uk_purchase_order_number UNIQUE (tenant_id, po_number),
    CONSTRAINT uk_purchase_order_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT fk_purchase_order_partner FOREIGN KEY (tenant_id, partner_id) REFERENCES partner (tenant_id, id),
    CONSTRAINT fk_purchase_order_supplier FOREIGN KEY (tenant_id, supplier_id) REFERENCES supplier (tenant_id, id),
    CONSTRAINT fk_purchase_order_order FOREIGN KEY (tenant_id, order_id) REFERENCES sales_order (tenant_id, id),
    CONSTRAINT chk_purchase_order_type CHECK (type IN ('CUSTOMER', 'SUPPLIER')),
    CONSTRAINT chk_purchase_order_status CHECK (status IN ('DRAFT', 'PLACED', 'CANCELLED')),
    CONSTRAINT chk_purchase_order_target CHECK (
        (type = 'SUPPLIER' AND supplier_id IS NOT NULL) OR (type = 'CUSTOMER' AND partner_id IS NOT NULL)),
    CONSTRAINT chk_purchase_order_currency CHECK (char_length(currency) = 3),
    CONSTRAINT chk_purchase_order_total CHECK (total >= 0)
);

CREATE INDEX idx_purchase_order_order ON purchase_order (tenant_id, order_id);
CREATE INDEX idx_purchase_order_supplier ON purchase_order (tenant_id, supplier_id, status);

CREATE TABLE purchase_order_line (
    id                uuid PRIMARY KEY,
    tenant_id         uuid           NOT NULL REFERENCES tenant (id),
    purchase_order_id uuid           NOT NULL,
    order_line_id     uuid,
    sku_id            uuid           NOT NULL,
    quantity          integer        NOT NULL,
    unit_cost         numeric(19, 4),
    total             numeric(19, 4) NOT NULL,
    CONSTRAINT fk_purchase_order_line_po FOREIGN KEY (tenant_id, purchase_order_id)
        REFERENCES purchase_order (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT chk_purchase_order_line_qty CHECK (quantity > 0),
    CONSTRAINT chk_purchase_order_line_total CHECK (total >= 0)
);

CREATE INDEX idx_purchase_order_line_po ON purchase_order_line (purchase_order_id);

ALTER TABLE purchase_order ENABLE ROW LEVEL SECURITY;
ALTER TABLE purchase_order FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON purchase_order
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE purchase_order_line ENABLE ROW LEVEL SECURITY;
ALTER TABLE purchase_order_line FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON purchase_order_line
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());
