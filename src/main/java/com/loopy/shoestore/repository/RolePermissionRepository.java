package com.loopy.shoestore.repository;

import com.loopy.shoestore.domain.AppModule;
import com.loopy.shoestore.domain.Role;
import com.loopy.shoestore.domain.RolePermission;

import java.util.List;

/**
 * Pure JDBC repository managing the dynamic role_permissions matrix.
 */
public class RolePermissionRepository {

    private static final RowMapper<RolePermission> MAPPER = rs -> new RolePermission(
            rs.getLong("id"),
            Role.valueOf(rs.getString("role")),
            AppModule.valueOf(rs.getString("module_code")),
            rs.getBoolean("can_view"),
            rs.getBoolean("can_create"),
            rs.getBoolean("can_update"),
            rs.getBoolean("can_delete")
    );

    private final JdbcHelper jdbc;

    public RolePermissionRepository(JdbcHelper jdbc) {
        this.jdbc = jdbc;
    }

    public List<RolePermission> findByRole(Role role) {
        String sql = """
                SELECT id, role, module_code, can_view, can_create, can_update, can_delete
                FROM role_permissions
                WHERE role = ?
                ORDER BY id ASC
                """;
        return jdbc.queryList(sql, MAPPER, role);
    }

    public List<RolePermission> findAll() {
        String sql = """
                SELECT id, role, module_code, can_view, can_create, can_update, can_delete
                FROM role_permissions
                ORDER BY role ASC, id ASC
                """;
        return jdbc.queryList(sql, MAPPER);
    }

    public void upsert(Role role, AppModule module, boolean canView, boolean canCreate,
                       boolean canUpdate, boolean canDelete) {
        String sql = """
                INSERT INTO role_permissions (role, module_code, can_view, can_create, can_update, can_delete)
                VALUES (?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE
                    can_view = VALUES(can_view),
                    can_create = VALUES(can_create),
                    can_update = VALUES(can_update),
                    can_delete = VALUES(can_delete)
                """;
        jdbc.update(sql, role, module.name(), canView, canCreate, canUpdate, canDelete);
    }
}
