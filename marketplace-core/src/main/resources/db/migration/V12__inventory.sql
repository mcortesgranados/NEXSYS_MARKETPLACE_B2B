-- V12: inventario y disponibilidad (WF-19, WF-20 y WF-21, etapa E6).
-- 1) inventory_node (WAREHOUSE, DROP_SHIP, MANUFACTURER, VIRTUAL; priority menor = preferido).
-- 2) stock_item: on_hand, reserved, allocated, safety_stock con CHECKs (nunca negativo y
--    on_hand >= reserved + allocated + safety_stock: no se sobrevende) y version para bloqueo optimista.
-- 3) stock_movement: libro append-only; quantity es el delta sobre on_hand (IN/RETURN > 0, OUT < 0,
--    ADJUST con signo, RESERVE/RELEASE 0) de modo que sum(quantity) = on_hand.
-- 4) availability_promise: ATP por SKU y nodo con lead_time_days, backorder_allowed, source y
--    observed_at OBLIGATORIO (nunca ATP sin observedAt).
-- 5) stock_reservation: HELD -> CONFIRMED (reserved -> allocated) | RELEASED | EXPIRED; indice unico
--    parcial (tenant_id, order_line_id) WHERE status IN ('HELD','CONFIRMED').
-- 6) backorder: solicitud OPEN -> RESOLVED | CANCELLED; unico parcial por linea en OPEN.
-- RLS ENABLE + FORCE + tenant_isolation en las seis tablas.

CREATE TABLE inventory_node (
    id         uuid PRIMARY KEY,
    tenant_id  uuid NOT NULL REFERENCES tenant (id),
    code       varchar(32) NOT NULL,
    name       varchar(120) NOT NULL,
    type       varchar(16) NOT NULL,
    country    varchar(2),
    priority   integer NOT NULL DEFAULT 100,
    status     varchar(16) NOT NULL DEFAULT 'ACTIVE',
    created_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uk_inventory_node_code UNIQUE (tenant_id, code),
    CONSTRAINT uk_inventory_node_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT chk_inventory_node_type CHECK (type IN ('WAREHOUSE', 'DROP_SHIP', 'MANUFACTURER', 'VIRTUAL')),
    CONSTRAINT chk_inventory_node_status CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT chk_inventory_node_priority CHECK (priority >= 0)
);

CREATE TABLE stock_item (
    id           uuid PRIMARY KEY,
    tenant_id    uuid NOT NULL REFERENCES tenant (id),
    node_id      uuid NOT NULL,
    sku_id       uuid NOT NULL,
    on_hand      integer NOT NULL DEFAULT 0,
    reserved     integer NOT NULL DEFAULT 0,
    allocated    integer NOT NULL DEFAULT 0,
    safety_stock integer NOT NULL DEFAULT 0,
    version      bigint NOT NULL DEFAULT 0,
    updated_at   timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT fk_stock_item_node FOREIGN KEY (tenant_id, node_id) REFERENCES inventory_node (tenant_id, id),
    CONSTRAINT fk_stock_item_sku FOREIGN KEY (tenant_id, sku_id) REFERENCES sku (tenant_id, id),
    CONSTRAINT uk_stock_item UNIQUE (tenant_id, node_id, sku_id),
    CONSTRAINT chk_stock_item_non_negative CHECK (on_hand >= 0 AND reserved >= 0 AND allocated >= 0 AND safety_stock >= 0),
    CONSTRAINT chk_stock_item_not_oversold CHECK (on_hand >= reserved + allocated + safety_stock)
);

CREATE INDEX idx_stock_item_tenant_sku ON stock_item (tenant_id, sku_id);

CREATE TABLE stock_movement (
    id            uuid PRIMARY KEY,
    tenant_id     uuid NOT NULL REFERENCES tenant (id),
    stock_item_id uuid NOT NULL REFERENCES stock_item (id),
    movement_type varchar(16) NOT NULL,
    quantity      integer NOT NULL,
    reason        varchar(200),
    reference_type varchar(32),
    reference_id  uuid,
    actor_id      uuid,
    created_at    timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT chk_stock_movement_type CHECK (movement_type IN ('IN', 'OUT', 'RESERVE', 'RELEASE', 'ADJUST', 'RETURN')),
    CONSTRAINT chk_stock_movement_quantity CHECK (
        (movement_type IN ('IN', 'RETURN') AND quantity > 0)
        OR (movement_type = 'OUT' AND quantity < 0)
        OR (movement_type = 'ADJUST' AND quantity <> 0)
        OR (movement_type IN ('RESERVE', 'RELEASE') AND quantity = 0))
);

CREATE INDEX idx_stock_movement_item ON stock_movement (tenant_id, stock_item_id, created_at);

CREATE TABLE availability_promise (
    id               uuid PRIMARY KEY,
    tenant_id        uuid NOT NULL REFERENCES tenant (id),
    sku_id           uuid NOT NULL,
    node_id          uuid NOT NULL,
    atp              integer NOT NULL,
    lead_time_days   integer NOT NULL DEFAULT 0,
    backorder_allowed boolean NOT NULL DEFAULT false,
    source           varchar(32) NOT NULL,
    observed_at      timestamptz NOT NULL,
    CONSTRAINT fk_availability_promise_sku FOREIGN KEY (tenant_id, sku_id) REFERENCES sku (tenant_id, id),
    CONSTRAINT fk_availability_promise_node FOREIGN KEY (tenant_id, node_id) REFERENCES inventory_node (tenant_id, id),
    CONSTRAINT uk_availability_promise UNIQUE (tenant_id, sku_id, node_id),
    CONSTRAINT chk_availability_promise_atp CHECK (atp >= 0 AND lead_time_days >= 0)
);

CREATE TABLE stock_reservation (
    id            uuid PRIMARY KEY,
    tenant_id     uuid NOT NULL REFERENCES tenant (id),
    order_id      uuid,
    order_line_id uuid NOT NULL,
    sku_id        uuid NOT NULL,
    node_id       uuid NOT NULL,
    quantity      integer NOT NULL,
    status        varchar(16) NOT NULL,
    expires_at    timestamptz,
    created_at    timestamptz NOT NULL DEFAULT now(),
    version       bigint NOT NULL DEFAULT 0,
    CONSTRAINT fk_stock_reservation_node FOREIGN KEY (tenant_id, node_id) REFERENCES inventory_node (tenant_id, id),
    CONSTRAINT chk_stock_reservation_status CHECK (status IN ('HELD', 'CONFIRMED', 'RELEASED', 'EXPIRED')),
    CONSTRAINT chk_stock_reservation_quantity CHECK (quantity > 0)
);

CREATE UNIQUE INDEX uk_stock_reservation_active ON stock_reservation (tenant_id, order_line_id)
    WHERE status IN ('HELD', 'CONFIRMED');
CREATE INDEX idx_stock_reservation_expiry ON stock_reservation (tenant_id, status, expires_at);

CREATE TABLE backorder (
    id            uuid PRIMARY KEY,
    tenant_id     uuid NOT NULL REFERENCES tenant (id),
    order_id      uuid NOT NULL,
    order_line_id uuid NOT NULL,
    sku_id        uuid NOT NULL,
    quantity      integer NOT NULL,
    reason        varchar(200),
    status        varchar(16) NOT NULL,
    created_at    timestamptz NOT NULL DEFAULT now(),
    resolved_at   timestamptz,
    CONSTRAINT chk_backorder_status CHECK (status IN ('OPEN', 'RESOLVED', 'CANCELLED')),
    CONSTRAINT chk_backorder_quantity CHECK (quantity > 0)
);

CREATE UNIQUE INDEX uk_backorder_active ON backorder (tenant_id, order_line_id) WHERE status = 'OPEN';

ALTER TABLE inventory_node ENABLE ROW LEVEL SECURITY;
ALTER TABLE inventory_node FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON inventory_node
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE stock_item ENABLE ROW LEVEL SECURITY;
ALTER TABLE stock_item FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON stock_item
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE stock_movement ENABLE ROW LEVEL SECURITY;
ALTER TABLE stock_movement FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON stock_movement
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE availability_promise ENABLE ROW LEVEL SECURITY;
ALTER TABLE availability_promise FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON availability_promise
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE stock_reservation ENABLE ROW LEVEL SECURITY;
ALTER TABLE stock_reservation FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON stock_reservation
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE backorder ENABLE ROW LEVEL SECURITY;
ALTER TABLE backorder FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON backorder
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

-- WF-21: los jobs (vencimiento de reservas y conciliacion) corren por tenant; esta funcion SECURITY DEFINER
-- permite listarlos al rol de aplicacion sin relajar la RLS de las tablas de negocio (mismo patron que
-- tenants_with_audit_events de V8_2).
CREATE OR REPLACE FUNCTION inventory_tenants() RETURNS SETOF uuid
    LANGUAGE sql SECURITY DEFINER STABLE
    SET search_path = public AS $$
    SELECT id FROM tenant;
$$;