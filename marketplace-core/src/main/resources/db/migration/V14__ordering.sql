-- V14: orden de venta y maquina de estados (WF-26).
-- El salto de numeracion es intencional: los numeros V4..V13 estan reservados en 06 para E2..E7.
-- Alcance de este corte: sin reservas de inventario reales (E6/E7), sin credito real (WF-27) y sin
-- conversion de cotizacion (WF-25); reservation_id es nullable y no tiene FK foranea todavia.
-- PostgreSQL 15+.

-- partner necesita la clave compuesta (tenant_id, id) para que la orden no pueda apuntar a un partner
-- de otro tenant ni siquiera si la aplicacion lo intenta.
ALTER TABLE partner
    ADD CONSTRAINT uk_partner_tenant_id UNIQUE (tenant_id, id);

CREATE TABLE sales_order (
    id                uuid PRIMARY KEY,
    tenant_id         uuid          NOT NULL REFERENCES tenant (id),
    partner_id        uuid          NOT NULL,
    end_customer_id   uuid,
    quote_id          uuid,
    quote_version_id  uuid,
    customer_po_id    uuid,
    status            varchar(32)   NOT NULL,
    currency          varchar(3)    NOT NULL,
    subtotal          numeric(19, 4) NOT NULL DEFAULT 0,
    discount_total    numeric(19, 4) NOT NULL DEFAULT 0,
    tax_total         numeric(19, 4) NOT NULL DEFAULT 0,
    total             numeric(19, 4) NOT NULL DEFAULT 0,
    credit_status     varchar(16)   NOT NULL,
    idempotency_key   varchar(64),
    created_at        timestamptz   NOT NULL,
    updated_at        timestamptz   NOT NULL,
    version           bigint        NOT NULL DEFAULT 0,
    CONSTRAINT uk_sales_order_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT fk_sales_order_partner_same_tenant FOREIGN KEY (tenant_id, partner_id) REFERENCES partner (tenant_id, id),
    CONSTRAINT chk_sales_order_status CHECK (status IN (
        'DRAFT', 'PENDING_VALIDATION', 'CONFIRMED', 'ALLOCATED', 'PARTIALLY_FULFILLED', 'FULFILLED',
        'INVOICED', 'CLOSED', 'ON_HOLD', 'BACKORDER', 'CANCELLED', 'RETURNED')),
    CONSTRAINT chk_sales_order_currency CHECK (char_length(currency) = 3),
    CONSTRAINT chk_sales_order_amounts CHECK (subtotal >= 0 AND discount_total >= 0 AND tax_total >= 0 AND total >= 0),
    CONSTRAINT chk_sales_order_credit_status CHECK (credit_status IN ('PENDING', 'APPROVED', 'REJECTED', 'RELEASED'))
);

CREATE INDEX idx_sales_order_tenant_status ON sales_order (tenant_id, status);
CREATE INDEX idx_sales_order_partner ON sales_order (tenant_id, partner_id);

-- 05 §2.4: una sola orden por version de cotizacion (se completa en WF-25; aqui queda la garantia de base).
CREATE UNIQUE INDEX uk_sales_order_quote_version ON sales_order (tenant_id, quote_version_id)
    WHERE quote_version_id IS NOT NULL;

CREATE TABLE sales_order_line (
    id               uuid PRIMARY KEY,
    tenant_id        uuid           NOT NULL REFERENCES tenant (id),
    order_id         uuid           NOT NULL,
    line_no          integer        NOT NULL,
    sku_id           uuid           NOT NULL,
    quantity         integer        NOT NULL,
    term_months      integer,
    unit_price       numeric(19, 4) NOT NULL,
    discount_amount  numeric(19, 4) NOT NULL DEFAULT 0,
    tax_amount       numeric(19, 4) NOT NULL DEFAULT 0,
    total            numeric(19, 4) NOT NULL,
    reservation_id   uuid,
    status           varchar(24)    NOT NULL,
    CONSTRAINT uk_sales_order_line_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT fk_sales_order_line_order FOREIGN KEY (tenant_id, order_id) REFERENCES sales_order (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT uk_sales_order_line_number UNIQUE (order_id, line_no),
    CONSTRAINT chk_sales_order_line_quantity CHECK (quantity > 0),
    CONSTRAINT chk_sales_order_line_term CHECK (term_months IS NULL OR term_months > 0),
    CONSTRAINT chk_sales_order_line_prices CHECK (unit_price >= 0 AND discount_amount >= 0 AND tax_amount >= 0 AND total >= 0),
    CONSTRAINT chk_sales_order_line_status CHECK (status IN ('OPEN', 'HELD', 'CONFIRMED', 'BACKORDER', 'RELEASED')),
    CONSTRAINT chk_sales_order_line_reservation CHECK (status NOT IN ('HELD', 'CONFIRMED') OR reservation_id IS NOT NULL)
);

CREATE INDEX idx_sales_order_line_order ON sales_order_line (order_id);

CREATE TABLE order_status_history (
    id           uuid PRIMARY KEY,
    tenant_id    uuid         NOT NULL REFERENCES tenant (id),
    order_id     uuid         NOT NULL,
    from_status  varchar(32),
    to_status    varchar(32)  NOT NULL,
    reason       varchar(500),
    actor_id     uuid         NOT NULL,
    occurred_at  timestamptz  NOT NULL,
    CONSTRAINT fk_order_status_history_order FOREIGN KEY (tenant_id, order_id) REFERENCES sales_order (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT chk_order_status_history_to CHECK (to_status IN (
        'DRAFT', 'PENDING_VALIDATION', 'CONFIRMED', 'ALLOCATED', 'PARTIALLY_FULFILLED', 'FULFILLED',
        'INVOICED', 'CLOSED', 'ON_HOLD', 'BACKORDER', 'CANCELLED', 'RETURNED'))
);

CREATE INDEX idx_order_status_history_order ON order_status_history (order_id, occurred_at);

CREATE TABLE order_fulfillment (
    id                uuid PRIMARY KEY,
    tenant_id         uuid         NOT NULL REFERENCES tenant (id),
    order_id          uuid         NOT NULL,
    order_line_id     uuid,
    type              varchar(16)  NOT NULL,
    supplier_id       uuid,
    inventory_node_id uuid,
    shipment_id       uuid,
    status            varchar(24)  NOT NULL,
    created_at        timestamptz  NOT NULL,
    CONSTRAINT fk_order_fulfillment_order FOREIGN KEY (tenant_id, order_id) REFERENCES sales_order (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_order_fulfillment_line FOREIGN KEY (tenant_id, order_line_id) REFERENCES sales_order_line (tenant_id, id),
    CONSTRAINT chk_order_fulfillment_type CHECK (type IN ('STOCK', 'DROP_SHIP', 'PROVISIONING')),
    CONSTRAINT chk_order_fulfillment_status CHECK (status IN ('PENDING', 'IN_PROGRESS', 'SHIPPED', 'DELIVERED', 'CANCELLED'))
);

CREATE INDEX idx_order_fulfillment_order ON order_fulfillment (order_id);

-- Aislamiento por tenant (mismo patron que V3): ENABLE + FORCE + politica.
ALTER TABLE sales_order ENABLE ROW LEVEL SECURITY;
ALTER TABLE sales_order FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON sales_order
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE sales_order_line ENABLE ROW LEVEL SECURITY;
ALTER TABLE sales_order_line FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON sales_order_line
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE order_status_history ENABLE ROW LEVEL SECURITY;
ALTER TABLE order_status_history FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON order_status_history
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE order_fulfillment ENABLE ROW LEVEL SECURITY;
ALTER TABLE order_fulfillment FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON order_fulfillment
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

-- WF-29: purga diaria de claves caducadas (job purge-idempotency, lote de 5000).
-- La purga cruza tenants y el rol marketplace_app no puede ver filas ajenas por RLS; por eso es una
-- funcion SECURITY DEFINER propiedad del rol que aplica migraciones (administrador). Solo borra filas
-- con expires_at < p_now y no devuelve datos: no abre un camino de lectura entre tenants.
CREATE OR REPLACE FUNCTION purge_expired_idempotency(p_now timestamptz, p_limit integer)
RETURNS integer
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    deleted integer;
BEGIN
    WITH expired AS (
        SELECT tenant_id, key
        FROM idempotency_record
        WHERE expires_at < p_now
        ORDER BY expires_at
        LIMIT p_limit
        FOR UPDATE SKIP LOCKED
    )
    DELETE FROM idempotency_record r
    USING expired e
    WHERE r.tenant_id = e.tenant_id AND r.key = e.key;
    GET DIAGNOSTICS deleted = ROW_COUNT;
    RETURN deleted;
END;
$$;
