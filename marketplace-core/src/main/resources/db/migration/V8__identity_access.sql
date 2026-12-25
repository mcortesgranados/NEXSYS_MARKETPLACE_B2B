-- V8: identidad, roles, permisos y credenciales de API (WF-12, parte 1 de E4).
-- 1) user_account: cuenta de usuario del tenant; idp_subject vincula la identidad del IdP y token_version
--    invalida los tokens ya emitidos (05 §7.2). 2) role, permission, role_permission y user_role: RBAC
--    con ambito de tenant. 3) api_credential: client credentials con secreto hasheado y dos claves
--    activas en rotacion (secret_hash + previous_secret_hash con vencimiento).
-- RLS ENABLE + FORCE + tenant_isolation en las seis tablas. PostgreSQL 15+.

CREATE TABLE user_account (
    id uuid PRIMARY KEY,
    tenant_id uuid NOT NULL REFERENCES tenant (id),
    email varchar(320) NOT NULL,
    display_name varchar(160) NOT NULL,
    status varchar(16) NOT NULL,
    idp_subject varchar(200),
    token_version integer NOT NULL DEFAULT 1,
    last_login_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    created_by uuid,
    updated_at timestamptz,
    updated_by uuid,
    version bigint NOT NULL DEFAULT 0,
    CONSTRAINT chk_user_account_status CHECK (status IN ('INVITED', 'ACTIVE', 'SUSPENDED')),
    CONSTRAINT chk_user_account_email CHECK (email = lower(email) AND position('@' in email) > 1),
    CONSTRAINT chk_user_account_token_version CHECK (token_version >= 1),
    CONSTRAINT uk_user_account_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT uk_user_account_email UNIQUE (tenant_id, email),
    CONSTRAINT uk_user_account_idp_subject UNIQUE (tenant_id, idp_subject)
);
CREATE INDEX idx_user_account_tenant ON user_account (tenant_id);

CREATE TABLE role (
    id uuid PRIMARY KEY,
    tenant_id uuid NOT NULL REFERENCES tenant (id),
    code varchar(64) NOT NULL,
    name varchar(120) NOT NULL,
    description varchar(400),
    created_at timestamptz NOT NULL DEFAULT now(),
    created_by uuid,
    updated_at timestamptz,
    updated_by uuid,
    version bigint NOT NULL DEFAULT 0,
    CONSTRAINT chk_role_code CHECK (code = upper(code) AND code ~ '^[A-Z][A-Z0-9_]{1,63}$'),
    CONSTRAINT uk_role_tenant_code UNIQUE (tenant_id, code),
    CONSTRAINT uk_role_tenant_id UNIQUE (tenant_id, id)
);
CREATE INDEX idx_role_tenant ON role (tenant_id);

CREATE TABLE permission (
    id uuid PRIMARY KEY,
    tenant_id uuid NOT NULL REFERENCES tenant (id),
    code varchar(96) NOT NULL,
    resource varchar(64) NOT NULL,
    action varchar(32) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT chk_permission_code CHECK (code = resource || ':' || action),
    CONSTRAINT uk_permission_tenant_code UNIQUE (tenant_id, code),
    CONSTRAINT uk_permission_tenant_id UNIQUE (tenant_id, id)
);
CREATE INDEX idx_permission_tenant ON permission (tenant_id);

CREATE TABLE role_permission (
    tenant_id uuid NOT NULL REFERENCES tenant (id),
    role_id uuid NOT NULL,
    permission_id uuid NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (role_id, permission_id),
    CONSTRAINT fk_role_permission_role FOREIGN KEY (tenant_id, role_id)
        REFERENCES role (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_role_permission_permission FOREIGN KEY (tenant_id, permission_id)
        REFERENCES permission (tenant_id, id) ON DELETE CASCADE
);
CREATE INDEX idx_role_permission_tenant ON role_permission (tenant_id);

CREATE TABLE user_role (
    tenant_id uuid NOT NULL REFERENCES tenant (id),
    user_id uuid NOT NULL,
    role_id uuid NOT NULL,
    assigned_at timestamptz NOT NULL DEFAULT now(),
    assigned_by uuid,
    PRIMARY KEY (user_id, role_id),
    CONSTRAINT fk_user_role_user FOREIGN KEY (tenant_id, user_id)
        REFERENCES user_account (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_user_role_role FOREIGN KEY (tenant_id, role_id)
        REFERENCES role (tenant_id, id) ON DELETE CASCADE
);
CREATE INDEX idx_user_role_tenant ON user_role (tenant_id);

CREATE TABLE api_credential (
    id uuid PRIMARY KEY,
    tenant_id uuid NOT NULL REFERENCES tenant (id),
    name varchar(120) NOT NULL,
    client_id varchar(64) NOT NULL,
    secret_hash varchar(100) NOT NULL,
    previous_secret_hash varchar(100),
    previous_secret_expires_at timestamptz,
    scopes varchar(512) NOT NULL DEFAULT '',
    status varchar(16) NOT NULL,
    expires_at timestamptz,
    last_used_at timestamptz,
    revoked_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    created_by uuid,
    updated_at timestamptz,
    updated_by uuid,
    version bigint NOT NULL DEFAULT 0,
    CONSTRAINT chk_api_credential_status CHECK (status IN ('ACTIVE', 'REVOKED')),
    CONSTRAINT chk_api_credential_revoked CHECK ((status = 'REVOKED') = (revoked_at IS NOT NULL)),
    CONSTRAINT chk_api_credential_rotation CHECK ((previous_secret_hash IS NULL) = (previous_secret_expires_at IS NULL)),
    CONSTRAINT uk_api_credential_client_id UNIQUE (client_id),
    CONSTRAINT uk_api_credential_tenant_id UNIQUE (tenant_id, id)
);
CREATE INDEX idx_api_credential_tenant ON api_credential (tenant_id);

-- Row Level Security: cada tenant solo ve y escribe sus cuentas, roles, permisos y credenciales.
ALTER TABLE user_account ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_account FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON user_account
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE role ENABLE ROW LEVEL SECURITY;
ALTER TABLE role FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON role
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE permission ENABLE ROW LEVEL SECURITY;
ALTER TABLE permission FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON permission
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE role_permission ENABLE ROW LEVEL SECURITY;
ALTER TABLE role_permission FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON role_permission
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE user_role ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_role FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON user_role
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE api_credential ENABLE ROW LEVEL SECURITY;
ALTER TABLE api_credential FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON api_credential
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());
