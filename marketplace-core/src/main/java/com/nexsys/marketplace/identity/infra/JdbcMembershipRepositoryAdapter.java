package com.nexsys.marketplace.identity.infra;

import com.nexsys.marketplace.identity.domain.MembershipRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/**
 * Adaptador JDBC de {@code user_role} y {@code role_permission} (WF-12). Las tablas de union no
 * tienen agregado propio; las consultas van con {@code app.tenant_id} fijado por la transaccion, asi
 * que la RLS garantiza que solo se resuelven filas del tenant.
 */
@Repository
public class JdbcMembershipRepositoryAdapter implements MembershipRepository {

    private final JdbcTemplate jdbc;

    public JdbcMembershipRepositoryAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean hasRole(UUID userId, UUID roleId) {
        Integer count = jdbc.queryForObject(
                "SELECT count(*) FROM user_role WHERE user_id = ? AND role_id = ?",
                Integer.class, userId, roleId);
        return count != null && count > 0;
    }

    @Override
    public void assignRole(UUID tenantId, UUID userId, UUID roleId, UUID assignedBy) {
        jdbc.update("""
                INSERT INTO user_role (tenant_id, user_id, role_id, assigned_at, assigned_by)
                VALUES (?, ?, ?, now(), ?)
                """, tenantId, userId, roleId, assignedBy);
    }

    @Override
    public boolean hasPermission(UUID roleId, UUID permissionId) {
        Integer count = jdbc.queryForObject(
                "SELECT count(*) FROM role_permission WHERE role_id = ? AND permission_id = ?",
                Integer.class, roleId, permissionId);
        return count != null && count > 0;
    }

    @Override
    public void grantPermission(UUID tenantId, UUID roleId, UUID permissionId) {
        jdbc.update("""
                INSERT INTO role_permission (tenant_id, role_id, permission_id, created_at)
                VALUES (?, ?, ?, now())
                """, tenantId, roleId, permissionId);
    }

    @Override
    public List<String> roleCodes(UUID userId) {
        return jdbc.queryForList("""
                SELECT r.code FROM user_role ur
                JOIN role r ON r.id = ur.role_id AND r.tenant_id = ur.tenant_id
                WHERE ur.user_id = ?
                ORDER BY r.code
                """, String.class, userId);
    }

    @Override
    public List<String> permissionCodes(UUID userId) {
        return jdbc.queryForList("""
                SELECT DISTINCT p.code FROM user_role ur
                JOIN role_permission rp ON rp.role_id = ur.role_id AND rp.tenant_id = ur.tenant_id
                JOIN permission p ON p.id = rp.permission_id AND p.tenant_id = rp.tenant_id
                WHERE ur.user_id = ?
                ORDER BY p.code
                """, String.class, userId);
    }
}
