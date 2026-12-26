-- Seed de desarrollo del Marketplace B2B de Nexsys (desde WF-05 / etapa E2).
-- Crece por etapa: lo que aun no existe queda como TODO con su paquete.
--   TODO(WF-06): supplier, supplier_product y costos.
--   WF-07 (hecho): partner_contact (el contacto con el correo de la cuenta es el que resuelve actor.partnerId).
--   TODO(E3/E5): partner_address de ejemplo y catalogo.
--   TODO(WF-08): contract, contract_rule y contract_commitment.
--   TODO(WF-10): product, sku y price_list.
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

COMMIT;
-- Comprobacion rapida tras ejecutarlo:
--   SELECT t.code AS tenant, p.code AS partner, m.code AS manufacturer, a.status, a.territory, a.segment
--   FROM manufacturer_authorization a
--   JOIN tenant t ON t.id = a.tenant_id
--   JOIN partner p ON p.id = a.partner_id
--   JOIN manufacturer m ON m.id = a.manufacturer_id;
