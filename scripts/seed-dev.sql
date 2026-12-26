-- Seed de desarrollo del Marketplace B2B de Nexsys (desde WF-05 / etapa E2).
-- Crece por etapa: lo que aun no existe queda como TODO con su paquete.
--   TODO(WF-06): supplier, supplier_product y costos.
--   WF-07 (hecho): partner_contact (el contacto con el correo de la cuenta es el que resuelve actor.partnerId).
--   WF-07 (hecho): partner_contact (el contacto con el correo de la cuenta es el que resuelve actor.partnerId).
--   WF-08 (hecho): contract, contract_rule y contract_commitment.
--   WF-09 (hecho): catalog, category (arbol Portatiles > Laptops, Servidores) y product_attribute.
--   WF-10 (hecho): product, sku y sku_attribute_value (producto PUBLISHED con un SKU y dos atributos).
--   TODO(E3/E5): partner_address de ejemplo y price_list; WF-11 publica la busqueda sobre este catalogo.
-- Uso (base local de pruebas, como rol administrador, que se salta la RLS):
--   psql -h 127.0.0.1 -p 55432 -U nexsys -d nexsys_it -v ON_ERROR_STOP=1 -f scripts/seed-dev.sql
-- Es idempotente: todos los INSERT llevan ON CONFLICT DO NOTHING. Los UUID son fijos para que las
-- pruebas manuales y el guion de demo apunten siempre a los mismos ids.

BEGIN;

-- 1) Tenant demo del portal del reseller (FE-01) y su usuario demo-portal con rol ADMIN.
INSERT INTO tenant (id, code, name, type, status, currency, timezone, created_at)
VALUES ('a1b2c3d4-0000-4000-8000-000000000001', 'PORTAL-DEMO', 'Portal demo (FE-01)', 'RESELLER', 'ACTIVE', 'COP',
        'America/Bogota', now())
ON CONFLICT (code) DO NOTHING;

INSERT INTO user_account (id, tenant_id, email, display_name, status, idp_subject, token_version)
VALUES ('b2c3d4e5-0000-4000-8000-000000000002', 'a1b2c3d4-0000-4000-8000-000000000001', 'demo@portal.local',
        'Manuela Demo', 'ACTIVE', 'demo-portal', 1)
ON CONFLICT (tenant_id, email) DO NOTHING;

INSERT INTO role (id, tenant_id, code, name)
VALUES ('c3d4e5f6-0000-4000-8000-000000000003', 'a1b2c3d4-0000-4000-8000-000000000001', 'ADMIN',
        'Administrador del tenant')
ON CONFLICT (tenant_id, code) DO NOTHING;

INSERT INTO user_role (tenant_id, user_id, role_id)
SELECT 'a1b2c3d4-0000-4000-8000-000000000001', 'b2c3d4e5-0000-4000-8000-000000000002', r.id
FROM role r
WHERE r.tenant_id = 'a1b2c3d4-0000-4000-8000-000000000001' AND r.code = 'ADMIN'
ON CONFLICT (user_id, role_id) DO NOTHING;

-- 2) Red comercial demo (WF-05): un partner y un fabricante con autorizacion y certificacion vigentes.
INSERT INTO partner (id, tenant_id, code, legal_name, type, tier, status, credit_limit, credit_currency, created_at, version)
VALUES ('d4e5f600-0000-4000-8000-000000000004', 'a1b2c3d4-0000-4000-8000-000000000001', 'P-DEMO', 'Partner demo S.A.S.',
        'RESELLER', 'GOLD', 'ACTIVE', 50000000, 'COP', now(), 0)
ON CONFLICT (tenant_id, code) DO NOTHING;

INSERT INTO manufacturer (id, code, legal_name, brand_name, status, country, website, created_at, version)
VALUES ('e5f60000-0000-4000-8000-000000000005', 'MFR-DEMO', 'Fabricante demo S.A.', 'Demo', 'ACTIVE', 'CO',
        'https://demo.example', now(), 0)
ON CONFLICT (code) DO NOTHING;

INSERT INTO manufacturer_program (id, manufacturer_id, code, name, tier, valid_from, valid_to, created_at)
VALUES ('f6000000-0000-4000-8000-000000000006', 'e5f60000-0000-4000-8000-000000000005', 'PARTNER', 'Programa de partners',
        'GOLD', DATE '2026-01-01', DATE '2027-12-31', now())
ON CONFLICT (manufacturer_id, code) DO NOTHING;

INSERT INTO manufacturer_authorization (id, tenant_id, manufacturer_id, partner_id, authorization_type, territory,
                                        segment, status, valid_from, valid_to, created_by, created_at, version)
VALUES ('0a000000-0000-4000-8000-000000000007', 'a1b2c3d4-0000-4000-8000-000000000001',
        'e5f60000-0000-4000-8000-000000000005', 'd4e5f600-0000-4000-8000-000000000004', 'RESELLER', 'CO', 'ENTERPRISE',
        'ACTIVE', DATE '2026-01-01', DATE '2027-12-31', 'b2c3d4e5-0000-4000-8000-000000000002', now(), 0)
ON CONFLICT DO NOTHING;

INSERT INTO certification (id, tenant_id, manufacturer_id, partner_id, code, status, valid_from, valid_to,
                           created_by, created_at, version)
VALUES ('0b000000-0000-4000-8000-000000000008', 'a1b2c3d4-0000-4000-8000-000000000001',
        'e5f60000-0000-4000-8000-000000000005', 'd4e5f600-0000-4000-8000-000000000004', 'SOL-ENTERPRISE', 'ACTIVE',
        DATE '2026-01-01', DATE '2027-12-31', 'b2c3d4e5-0000-4000-8000-000000000002', now(), 0)
ON CONFLICT (tenant_id, partner_id, manufacturer_id, code) DO NOTHING;

-- 3) WF-07: contacto de P-DEMO con el correo de la cuenta demo; es el que resuelve actor.partnerId en
-- PartnerActorAttributesResolver (policy actor.partnerId == resource.partnerId).
INSERT INTO partner_contact (id, tenant_id, partner_id, name, email, phone, role, created_at)
VALUES ('0c000000-0000-4000-8000-000000000009', 'a1b2c3d4-0000-4000-8000-000000000001',
        'd4e5f600-0000-4000-8000-000000000004', 'Manuela Demo', 'demo@portal.local', NULL, 'OWNER', now())
ON CONFLICT (tenant_id, partner_id, email) DO NOTHING;

-- 4) WF-08: contrato marco ACTIVE entre P-DEMO y MFR-DEMO, con una regla de descuento de fabricante y un
-- compromiso trimestral (minimo 10 unidades / 1000 COP) para el primer trimestre de 2026.
INSERT INTO contract (id, tenant_id, partner_id, manufacturer_id, code, type, status, currency, valid_from, valid_to,
                      payment_terms, credit_limit, auto_renew, created_at, version)
VALUES ('0d000000-0000-4000-8000-00000000000a', 'a1b2c3d4-0000-4000-8000-000000000001',
        'd4e5f600-0000-4000-8000-000000000004', 'e5f60000-0000-4000-8000-000000000005', 'CTR-DEMO', 'FRAMEWORK',
        'ACTIVE', 'COP', DATE '2026-01-01', DATE '2027-12-31', 30, 50000000, true, now(), 0)
ON CONFLICT (tenant_id, code) DO NOTHING;

INSERT INTO contract_rule (id, tenant_id, contract_id, rule_type, scope, scope_ref, value_json, priority, stackable,
                           created_at, version)
VALUES ('0e000000-0000-4000-8000-00000000000b', 'a1b2c3d4-0000-4000-8000-000000000001',
        '0d000000-0000-4000-8000-00000000000a', 'DISCOUNT', 'MANUFACTURER', NULL, '{"percent": 8}'::jsonb, 100, true,
        now(), 0)
ON CONFLICT (tenant_id, contract_id, rule_type, priority) DO NOTHING;

INSERT INTO contract_commitment (id, tenant_id, contract_id, period_start, period_end, minimum_quantity, minimum_amount,
                                 currency, consumed_quantity, consumed_amount, status, created_at, version)
VALUES ('0f000000-0000-4000-8000-00000000000c', 'a1b2c3d4-0000-4000-8000-000000000001',
        '0d000000-0000-4000-8000-00000000000a', DATE '2026-01-01', DATE '2026-03-31', 10, 1000, 'COP', 0, 0, 'OPEN',
        now(), 0)
ON CONFLICT (tenant_id, contract_id, period_start) DO NOTHING;

-- 5) WF-09: catalogo demo con arbol de categorias y atributos filtrables (ram_gb, storage_gb, form_factor).
INSERT INTO catalog (id, tenant_id, name, status, default_currency, default_locale, created_at, version)
VALUES ('1a000000-0000-4000-8000-00000000000d', 'a1b2c3d4-0000-4000-8000-000000000001', 'Catálogo demo', 'ACTIVE',
        'COP', 'es-CO', now(), 0)
ON CONFLICT (tenant_id, name) DO NOTHING;

INSERT INTO category (id, tenant_id, catalog_id, parent_id, name, path, status, created_at, version)
VALUES ('1b000000-0000-4000-8000-00000000000e', 'a1b2c3d4-0000-4000-8000-000000000001',
        '1a000000-0000-4000-8000-00000000000d', NULL, 'Portátiles', 'portatiles', 'ACTIVE', now(), 0),
       ('1c000000-0000-4000-8000-00000000000f', 'a1b2c3d4-0000-4000-8000-000000000001',
        '1a000000-0000-4000-8000-00000000000d', '1b000000-0000-4000-8000-00000000000e', 'Laptops',
        'portatiles/laptops', 'ACTIVE', now(), 0),
       ('1d000000-0000-4000-8000-000000000010', 'a1b2c3d4-0000-4000-8000-000000000001',
        '1a000000-0000-4000-8000-00000000000d', NULL, 'Servidores', 'servidores', 'ACTIVE', now(), 0)
ON CONFLICT (tenant_id, catalog_id, path) DO NOTHING;

INSERT INTO product_attribute (id, tenant_id, catalog_id, code, name, type, unit, filterable, created_at, version)
VALUES ('1e000000-0000-4000-8000-000000000011', 'a1b2c3d4-0000-4000-8000-000000000001',
        '1a000000-0000-4000-8000-00000000000d', 'ram_gb', 'Memoria RAM', 'NUMBER', 'GB', true, now(), 0),
       ('1f000000-0000-4000-8000-000000000012', 'a1b2c3d4-0000-4000-8000-000000000001',
        '1a000000-0000-4000-8000-00000000000d', 'storage_gb', 'Almacenamiento', 'NUMBER', 'GB', true, now(), 0),
       ('20000000-0000-4000-8000-000000000013', 'a1b2c3d4-0000-4000-8000-000000000001',
        '1a000000-0000-4000-8000-00000000000d', 'form_factor', 'Formato', 'ENUM', NULL, true, now(), 0)
ON CONFLICT (tenant_id, catalog_id, code) DO NOTHING;

-- 6) WF-10/WF-11: producto demo PUBLISHED en la categoria Laptops con un SKU, sus atributos normalizados y
--    el search_text normalizado que usa la busqueda (mismo formato que SearchText.compose: nombre + SKU + atributos).
INSERT INTO product (id, tenant_id, catalog_id, manufacturer_id, category_id, type, status, name, description,
                     created_at, updated_at, published_at, version, search_text)
VALUES ('2a000000-0000-4000-8000-000000000014', 'a1b2c3d4-0000-4000-8000-000000000001',
        '1a000000-0000-4000-8000-00000000000d', 'e5f60000-0000-4000-8000-000000000005',
        '1c000000-0000-4000-8000-00000000000f', 'HARDWARE', 'PUBLISHED', 'Laptop Nexsys 14',
        'Portátil corporativo 14 pulgadas, 16 GB de RAM y 512 GB de disco', now(), now(), now(), 0,
        'laptop nexsys 14 laptop nexsys 14 16gb 512gb')
ON CONFLICT (id) DO NOTHING;

INSERT INTO sku (id, tenant_id, product_id, sku_code, name, uom, tax_category, status, created_at, version)
VALUES ('2b000000-0000-4000-8000-000000000015', 'a1b2c3d4-0000-4000-8000-000000000001',
        '2a000000-0000-4000-8000-000000000014', 'NEX-LAP14-16-512', 'Laptop Nexsys 14 16GB 512GB', 'UNIT',
        'STANDARD', 'ACTIVE', now(), 0)
ON CONFLICT (tenant_id, sku_code) DO NOTHING;

INSERT INTO sku_attribute_value (id, tenant_id, sku_id, attribute_id, raw_value, normalized_value, created_at)
VALUES ('2c000000-0000-4000-8000-000000000016', 'a1b2c3d4-0000-4000-8000-000000000001',
        '2b000000-0000-4000-8000-000000000015', '1e000000-0000-4000-8000-000000000011', '16', '16', now()),
       ('2d000000-0000-4000-8000-000000000017', 'a1b2c3d4-0000-4000-8000-000000000001',
        '2b000000-0000-4000-8000-000000000015', '1f000000-0000-4000-8000-000000000012', '512', '512', now())
ON CONFLICT (tenant_id, sku_id, attribute_id) DO NOTHING;

COMMIT;

-- WF-11: estadisticas del planificador para la busqueda del catalogo (autovacuum tambien las mantiene;
-- tras una carga masiva conviene ejecutar ANALYZE a mano).
ANALYZE product;
ANALYZE sku;
ANALYZE sku_attribute_value;
ANALYZE category;

-- Comprobacion rapida tras ejecutarlo:
--   SELECT t.code AS tenant, p.code AS partner, m.code AS manufacturer, a.status, a.territory, a.segment
--   FROM manufacturer_authorization a
--   JOIN tenant t ON t.id = a.tenant_id
--   JOIN partner p ON p.id = a.partner_id
--   JOIN manufacturer m ON m.id = a.manufacturer_id;
