package com.loopy.shoestore.repository;

import com.loopy.shoestore.common.PageResult;
import com.loopy.shoestore.domain.AuditLog;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class AuditLogRepository {

    private static final RowMapper<AuditLog> MAPPER = rs -> new AuditLog(
            rs.getLong("id"),
            JdbcHelper.getNullableLong(rs, "actor_id"),
            rs.getString("actor_username"),
            rs.getString("action"),
            rs.getString("entity_type"),
            rs.getString("entity_id"),
            rs.getString("old_value_json"),
            rs.getString("new_value_json"),
            JdbcHelper.toLocalDateTime(rs.getTimestamp("created_at"))
    );

    private final JdbcHelper jdbc;

    public AuditLogRepository(JdbcHelper jdbc) {
        this.jdbc = jdbc;
    }

    public long create(Long actorId, String actorUsername, String action, String entityType,
                       String entityId, String oldValueJson, String newValueJson) {
        String sql = """
                INSERT INTO audit_logs
                    (actor_id, actor_username, action, entity_type, entity_id, old_value_json, new_value_json)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """;
        return jdbc.insertAndReturnKey(sql, actorId, actorUsername, action, entityType, entityId, oldValueJson, newValueJson);
    }

    public PageResult<AuditLog> search(String actorUsername, String action, String entityType,
                                       LocalDateTime from, LocalDateTime to, int page, int size) {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> params = new ArrayList<>();

        if (actorUsername != null && !actorUsername.isBlank()) {
            where.append(" AND LOWER(actor_username) LIKE ?");
            params.add("%" + actorUsername.trim().toLowerCase() + "%");
        }
        if (action != null && !action.isBlank()) {
            where.append(" AND LOWER(action) LIKE ?");
            params.add("%" + action.trim().toLowerCase() + "%");
        }
        if (entityType != null && !entityType.isBlank()) {
            where.append(" AND entity_type = ?");
            params.add(entityType.trim());
        }
        if (from != null) {
            where.append(" AND created_at >= ?");
            params.add(from);
        }
        if (to != null) {
            where.append(" AND created_at <= ?");
            params.add(to);
        }

        long total = jdbc.queryForLong("SELECT COUNT(*) FROM audit_logs" + where, params.toArray());

        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(size);
        pageParams.add(page * size);

        String dataSql = """
                SELECT id, actor_id, actor_username, action, entity_type, entity_id,
                       old_value_json, new_value_json, created_at
                FROM audit_logs
                """ + where + " ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?";
        List<AuditLog> items = jdbc.queryList(dataSql, MAPPER, pageParams.toArray());
        return new PageResult<>(items, total, page, size);
    }
}
