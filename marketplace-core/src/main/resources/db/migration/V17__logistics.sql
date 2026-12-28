-- V17: logistica y fulfillment (E11: WF-38 envios, seriales y POD; WF-39 RMA y compensaciones).
-- PostgreSQL 15+. Todas las tablas llevan tenant_id y RLS ENABLE + FORCE con la politica tenant_isolation.

-- La entrega logistica deja su avance en la linea de la orden: es lo que permite validar un RMA
-- (no se devuelve lo que no se entrego) y decidir PARTIALLY_FULFILLED vs FULFILLED.
ALTER TABLE sales_order_line
    ADD COLUMN delivered_quantity integer NOT NULL DEFAULT 0;
ALTER TABLE sales_order_line
    ADD CONSTRAINT chk_sales_order_line_delivered
    CHECK (delivered_quantity >= 0 AND delivered_quantity <= quantity);

CREATE TABLE shipment (
    id               uuid PRIMARY KEY,
    tenant_id        uuid         NOT NULL REFERENCES tenant (id),
    order_id         uuid         NOT NULL,
    carrier          varchar(120) NOT NULL,
    tracking_number  varchar(120),
    status           varchar(16)  NOT NULL,
    shipped_at       timestamptz,
    delivered_at     timestamptz,
    created_at       timestamptz  NOT NULL,
    updated_at       timestamptz  NOT NULL,
    version          bigint       NOT NULL DEFAULT 0,
    CONSTRAINT uk_shipment_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT chk_shipment_status CHECK (status IN ('CREATED', 'PICKING', 'SHIPPED', 'IN_TRANSIT', 'DELIVERED',
                                                      'FAILED', 'RETURNED', 'CANCELLED')),
    CONSTRAINT chk_shipment_tracking CHECK (tracking_number IS NULL OR length(tracking_number) > 0)
);
CREATE INDEX idx_shipment_order ON shipment (tenant_id, order_id);
CREATE INDEX idx_shipment_status ON shipment (tenant_id, status);

CREATE TABLE serial (
    id                  uuid PRIMARY KEY,
    tenant_id           uuid         NOT NULL REFERENCES tenant (id),
    sku_id              uuid         NOT NULL,
    serial_number       varchar(120) NOT NULL,
    status              varchar(16)  NOT NULL,
    warehouse_id        uuid,
    warranty_start      date,
    warranty_end        date,
    active_shipment_id  uuid,
    created_at          timestamptz  NOT NULL,
    updated_at          timestamptz  NOT NULL,
    version             bigint       NOT NULL DEFAULT 0,
    CONSTRAINT uk_serial_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT uk_serial_tenant_number UNIQUE (tenant_id, serial_number),
    CONSTRAINT chk_serial_status CHECK (status IN ('IN_STOCK', 'IN_TRANSIT', 'DELIVERED', 'RETURNED', 'SCRAPPED')),
    CONSTRAINT chk_serial_warranty CHECK (warranty_start IS NULL OR warranty_end IS NULL OR warranty_end >= warranty_start)
);

-- Un serial no puede estar en dos envios activos: indice unico parcial sobre active_shipment_id
-- (se limpia al entregar, cancelar o devolver). Es la ultima defensa de la invariante SM-06.
CREATE UNIQUE INDEX uk_serial_active_shipment ON serial (active_shipment_id)
    WHERE active_shipment_id IS NOT NULL;
CREATE INDEX idx_serial_sku ON serial (tenant_id, sku_id);

CREATE TABLE shipment_line (
    id             uuid PRIMARY KEY,
    tenant_id      uuid    NOT NULL REFERENCES tenant (id),
    shipment_id    uuid    NOT NULL,
    line_no        integer NOT NULL,
    order_line_id  uuid    NOT NULL,
    quantity       integer NOT NULL,
    serial_id      uuid,
    CONSTRAINT fk_shipment_line_shipment FOREIGN KEY (tenant_id, shipment_id)
        REFERENCES shipment (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_shipment_line_serial FOREIGN KEY (tenant_id, serial_id)
        REFERENCES serial (tenant_id, id),
    CONSTRAINT uk_shipment_line_number UNIQUE (shipment_id, line_no),
    CONSTRAINT chk_shipment_line_quantity CHECK (quantity > 0)
);
CREATE INDEX idx_shipment_line_shipment ON shipment_line (tenant_id, shipment_id);
CREATE INDEX idx_shipment_line_order_line ON shipment_line (tenant_id, order_line_id);

CREATE TABLE tracking_event (
    id           uuid PRIMARY KEY,
    tenant_id    uuid         NOT NULL REFERENCES tenant (id),
    shipment_id  uuid         NOT NULL,
    code         varchar(40)  NOT NULL,
    description  varchar(300),
    occurred_at  timestamptz  NOT NULL,
    source       varchar(40),
    created_at   timestamptz  NOT NULL,
    CONSTRAINT fk_tracking_event_shipment FOREIGN KEY (tenant_id, shipment_id)
        REFERENCES shipment (tenant_id, id) ON DELETE CASCADE
);
CREATE INDEX idx_tracking_event_shipment ON tracking_event (tenant_id, shipment_id, occurred_at);

CREATE TABLE proof_of_delivery (
    id            uuid PRIMARY KEY,
    tenant_id     uuid         NOT NULL REFERENCES tenant (id),
    shipment_id   uuid         NOT NULL,
    received_by   varchar(160) NOT NULL,
    document_url  varchar(500),
    delivered_at  timestamptz  NOT NULL,
    created_at    timestamptz  NOT NULL,
    CONSTRAINT fk_pod_shipment FOREIGN KEY (tenant_id, shipment_id)
        REFERENCES shipment (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT uk_pod_shipment UNIQUE (tenant_id, shipment_id),
    CONSTRAINT chk_pod_received_by CHECK (length(btrim(received_by)) > 0)
);
CREATE INDEX idx_pod_shipment ON proof_of_delivery (tenant_id, shipment_id);

CREATE TABLE rma (
    id              uuid PRIMARY KEY,
    tenant_id       uuid         NOT NULL REFERENCES tenant (id),
    order_id        uuid         NOT NULL,
    order_line_id   uuid         NOT NULL,
    sku_id          uuid         NOT NULL,
    serial_id       uuid,
    quantity        integer      NOT NULL,
    reason          varchar(500) NOT NULL,
    status          varchar(16)  NOT NULL,
    resolution      varchar(16),
    stock_node_id   uuid,
    credit_note_id  uuid,
    credit_amount   numeric(19, 4) NOT NULL DEFAULT 0,
    created_at      timestamptz  NOT NULL,
    updated_at      timestamptz  NOT NULL,
    version         bigint       NOT NULL DEFAULT 0,
    CONSTRAINT uk_rma_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT fk_rma_serial FOREIGN KEY (tenant_id, serial_id) REFERENCES serial (tenant_id, id),
    CONSTRAINT chk_rma_quantity CHECK (quantity > 0),
    CONSTRAINT chk_rma_credit_amount CHECK (credit_amount >= 0),
    CONSTRAINT chk_rma_status CHECK (status IN ('REQUESTED', 'APPROVED', 'REJECTED', 'RECEIVED', 'CREDITED', 'CLOSED')),
    CONSTRAINT chk_rma_resolution CHECK (resolution IS NULL OR resolution IN ('RESTOCK', 'SCRAP')),
    CONSTRAINT chk_rma_resolution_status CHECK (resolution IS NULL OR status IN ('RECEIVED', 'CREDITED', 'CLOSED'))
);
CREATE INDEX idx_rma_order ON rma (tenant_id, order_id);
CREATE INDEX idx_rma_order_line ON rma (tenant_id, order_line_id);
CREATE INDEX idx_rma_status ON rma (tenant_id, status);

-- RLS: misma politica que V3/V14/V15/V16 (app_tenant_id() sale de set_config('app.tenant_id', ?, true)).
DO $$
DECLARE
    t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['shipment', 'shipment_line', 'serial', 'tracking_event', 'proof_of_delivery', 'rma']
    LOOP
        EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
        EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
        EXECUTE format('CREATE POLICY tenant_isolation ON %I USING (tenant_id = app_tenant_id()) WITH CHECK (tenant_id = app_tenant_id())', t);
    END LOOP;
END
$$;
