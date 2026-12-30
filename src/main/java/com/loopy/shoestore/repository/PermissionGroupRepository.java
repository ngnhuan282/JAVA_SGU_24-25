package com.loopy.shoestore.repository;

import com.loopy.shoestore.domain.AppModule;
import com.loopy.shoestore.domain.GroupPermission;
import com.loopy.shoestore.domain.PermissionGroup;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Pure JDBC repository managing dynamic custom permission_groups and permission_group_items.
 */
public class PermissionGroupRepository {

    private static final String GROUP_SELECT = """
            SELECT pg.id, pg.code, pg.name, pg.description, pg.is_system, pg.is_active,
                   (SELECT COUNT(*) FROM accounts a WHERE a.permission_group_id = pg.id) AS assigned_count,
                   pg.created_at, pg.updated_at
            FROM permission_groups pg
            """;

    private static final RowMapper<PermissionGroup> GROUP_MAPPER = rs -> new PermissionGroup(
            rs.getLong("id"),
            rs.getString("code"),
            rs.getString("name"),
            rs.getString("description"),
            rs.getBoolean("is_system"),
            rs.getBoolean("is_active"),
            rs.getInt("assigned_count"),
            JdbcHelper.toLocalDateTime(rs.getTimestamp("created_at")),
            JdbcHelper.toLocalDateTime(rs.getTimestamp("updated_at"))
    );

    private static final RowMapper<GroupPermission> ITEM_MAPPER = rs -> new GroupPermission(
            rs.getLong("id"),
            rs.getLong("group_id"),
            AppModule.valueOf(rs.getString("module_code")),
            rs.getBoolean("can_view"),
            rs.getBoolean("can_create"),
            rs.getBoolean("can_update"),
            rs.getBoolean("can_delete")
    );

    private final JdbcHelper jdbc;

    public PermissionGroupRepository(JdbcHelper jdbc) {
        this.jdbc = jdbc;
    }

    public List<PermissionGroup> findAll(String keyword, boolean activeOnly) {
        StringBuilder sql = new StringBuilder(GROUP_SELECT + " WHERE 1=1");
        List<Object> params = new ArrayList<>();
        if (activeOnly) {
            sql.append(" AND pg.is_active = TRUE");
        }
        if (keyword != null && !keyword.isBlank()) {
            String like = "%" + keyword.trim().toLowerCase() + "%";
            sql.append(" AND (LOWER(pg.code) LIKE ? OR LOWER(pg.name) LIKE ? OR LOWER(COALESCE(pg.description, '')) LIKE ?)");
            params.add(like);
            params.add(like);
            params.add(like);
        }
        sql.append(" ORDER BY pg.is_system DESC, pg.id ASC");
        return jdbc.queryList(sql.toString(), GROUP_MAPPER, params.toArray());
    }

    public Optional<PermissionGroup> findById(long id) {
        return jdbc.queryOne(GROUP_SELECT + " WHERE pg.id = ?", GROUP_MAPPER, id);
    }

    public Optional<PermissionGroup> findByCode(String code) {
        return jdbc.queryOne(GROUP_SELECT + " WHERE LOWER(pg.code) = LOWER(?)", GROUP_MAPPER, code);
    }

    public Optional<PermissionGroup> findByNameIgnoreCase(String name) {
        return jdbc.queryOne(GROUP_SELECT + " WHERE LOWER(pg.name) = LOWER(?)", GROUP_MAPPER, name);
    }

    public String nextGroupCode() {
        long nextNum = jdbc.queryForLong(
                "SELECT COALESCE(MAX(CAST(SUBSTRING(code, 3) AS UNSIGNED)), 0) + 1 FROM permission_groups WHERE code REGEXP '^NQ[0-9]+$'"
        );
        return String.format("NQ%03d", nextNum);
    }

    public long create(String code, String name, String description) {
        String sql = "INSERT INTO permission_groups (code, name, description, is_system, is_active) VALUES (?, ?, ?, FALSE, TRUE)";
        return jdbc.insertAndReturnKey(sql, code, name, description);
    }

    public int update(long id, String name, String description, boolean active) {
        String sql = "UPDATE permission_groups SET name = ?, description = ?, is_active = ? WHERE id = ?";
        return jdbc.update(sql, name, description, active, id);
    }

    public int deleteById(long id) {
        return jdbc.update("DELETE FROM permission_groups WHERE id = ?", id);
    }

    public long countAssignedAccounts(long groupId) {
        return jdbc.queryForLong("SELECT COUNT(*) FROM accounts WHERE permission_group_id = ?", groupId);
    }

    public List<GroupPermission> findItemsByGroupId(long groupId) {
        String sql = """
                SELECT id, group_id, module_code, can_view, can_create, can_update, can_delete
                FROM permission_group_items
                WHERE group_id = ?
                ORDER BY id ASC
                """;
        return jdbc.queryList(sql, ITEM_MAPPER, groupId);
    }

    public void upsertItem(long groupId, AppModule module, boolean canView, boolean canCreate,
                           boolean canUpdate, boolean canDelete) {
        String sql = """
                INSERT INTO permission_group_items (group_id, module_code, can_view, can_create, can_update, can_delete)
                VALUES (?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE
                    can_view = VALUES(can_view),
                    can_create = VALUES(can_create),
                    can_update = VALUES(can_update),
                    can_delete = VALUES(can_delete)
                """;
        jdbc.update(sql, groupId, module.name(), canView, canCreate, canUpdate, canDelete);
    }
}
