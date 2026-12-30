package com.loopy.shoestore.repository;

import com.loopy.shoestore.common.PageResult;
import com.loopy.shoestore.domain.MovementType;
import com.loopy.shoestore.domain.StockMovement;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class StockMovementRepository {

    private static final String BASE_SELECT = """
            SELECT sm.id, sm.variant_id, v.sku, p.name AS product_name, v.color, v.size,
                   sm.quantity_change, sm.balance_after, sm.movement_type, sm.reference_code,
                   sm.note, sm.created_by, e.full_name AS created_by_name, sm.created_at
            FROM stock_movements sm
            JOIN product_variants v ON v.id = sm.variant_id
            JOIN products p ON p.id = v.product_id
            JOIN employees e ON e.id = sm.created_by
            """;

    private static final RowMapper<StockMovement> MAPPER = rs -> new StockMovement(
            rs.getLong("id"),
            rs.getLong("variant_id"),
            rs.getString("sku"),
            rs.getString("product_name"),
            rs.getString("color"),
            rs.getInt("size"),
            rs.getInt("quantity_change"),
            rs.getInt("balance_after"),
            MovementType.valueOf(rs.getString("movement_type")),
            rs.getString("reference_code"),
            rs.getString("note"),
            rs.getLong("created_by"),
            rs.getString("created_by_name"),
            JdbcHelper.toLocalDateTime(rs.getTimestamp("created_at"))
    );

    private final JdbcHelper jdbc;

    public StockMovementRepository(JdbcHelper jdbc) {
        this.jdbc = jdbc;
    }

    public long create(long variantId, int quantityChange, int balanceAfter,
                       MovementType movementType, String referenceCode, String note, long createdBy) {
        String sql = """
                INSERT INTO stock_movements
                    (variant_id, quantity_change, balance_after, movement_type, reference_code, note, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """;
        return jdbc.insertAndReturnKey(sql, variantId, quantityChange, balanceAfter, movementType, referenceCode, note, createdBy);
    }

    public List<StockMovement> findByReferenceCode(String referenceCode) {
        return jdbc.queryList(
                BASE_SELECT + " WHERE sm.reference_code = ? ORDER BY sm.id ASC",
                MAPPER,
                referenceCode
        );
    }

    public PageResult<StockMovement> search(Long variantId, MovementType type,
                                            LocalDateTime from, LocalDateTime to, int page, int size) {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> params = new ArrayList<>();

        if (variantId != null) {
            where.append(" AND sm.variant_id = ?");
            params.add(variantId);
        }
        if (type != null) {
            where.append(" AND sm.movement_type = ?");
            params.add(type);
        }
        if (from != null) {
            where.append(" AND sm.created_at >= ?");
            params.add(from);
        }
        if (to != null) {
            where.append(" AND sm.created_at <= ?");
            params.add(to);
        }

        long total = jdbc.queryForLong("SELECT COUNT(*) FROM stock_movements sm" + where, params.toArray());

        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(size);
        pageParams.add(page * size);

        List<StockMovement> items = jdbc.queryList(
                BASE_SELECT + where + " ORDER BY sm.created_at DESC, sm.id DESC LIMIT ? OFFSET ?",
                MAPPER,
                pageParams.toArray()
        );
        return new PageResult<>(items, total, page, size);
    }
}
