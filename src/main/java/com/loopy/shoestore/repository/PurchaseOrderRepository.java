package com.loopy.shoestore.repository;

import com.loopy.shoestore.common.PageResult;
import com.loopy.shoestore.domain.PurchaseOrder;
import com.loopy.shoestore.domain.PurchaseOrderItem;
import com.loopy.shoestore.domain.PurchaseOrderStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

public class PurchaseOrderRepository {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private static final String HEADER_SELECT = """
            SELECT po.id, po.po_code,
                   po.supplier_id, s.code AS supplier_code, s.name AS supplier_name,
                   po.employee_id, e.code AS employee_code, e.full_name AS employee_name,
                   po.total_amount, po.status, po.note, po.created_at, po.completed_at, po.updated_at
            FROM purchase_orders po
            JOIN suppliers s ON s.id = po.supplier_id
            JOIN employees e ON e.id = po.employee_id
            """;

    private static final String ITEM_SELECT = """
            SELECT poi.id, poi.purchase_order_id, poi.variant_id,
                   v.sku, p.name AS product_name, v.color, v.size,
                   poi.quantity, poi.import_price, poi.line_total
            FROM purchase_order_items poi
            JOIN product_variants v ON v.id = poi.variant_id
            JOIN products p ON p.id = v.product_id
            WHERE poi.purchase_order_id = ?
            ORDER BY poi.id ASC
            """;

    private static final RowMapper<PurchaseOrder> HEADER_MAPPER = rs -> new PurchaseOrder(
            rs.getLong("id"),
            rs.getString("po_code"),
            rs.getLong("supplier_id"),
            rs.getString("supplier_code"),
            rs.getString("supplier_name"),
            rs.getLong("employee_id"),
            rs.getString("employee_code"),
            rs.getString("employee_name"),
            rs.getBigDecimal("total_amount"),
            PurchaseOrderStatus.valueOf(rs.getString("status")),
            rs.getString("note"),
            JdbcHelper.toLocalDateTime(rs.getTimestamp("created_at")),
            JdbcHelper.toLocalDateTime(rs.getTimestamp("completed_at")),
            JdbcHelper.toLocalDateTime(rs.getTimestamp("updated_at")),
            List.of()
    );

    private static final RowMapper<PurchaseOrderItem> ITEM_MAPPER = rs -> new PurchaseOrderItem(
            rs.getLong("id"),
            rs.getLong("purchase_order_id"),
            rs.getLong("variant_id"),
            rs.getString("sku"),
            rs.getString("product_name"),
            rs.getString("color"),
            rs.getInt("size"),
            rs.getInt("quantity"),
            rs.getBigDecimal("import_price"),
            rs.getBigDecimal("line_total")
    );

    private final JdbcHelper jdbc;
    private final ConcurrentHashMap<String, AtomicLong> dailyCounters = new ConcurrentHashMap<>();

    public PurchaseOrderRepository(JdbcHelper jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<PurchaseOrder> findById(long id) {
        return jdbc.queryOne(HEADER_SELECT + " WHERE po.id = ?", HEADER_MAPPER, id)
                .map(po -> po.withItems(findItems(po.id())));
    }

    public Optional<PurchaseOrder> findByIdForUpdate(long id) {
        return jdbc.queryOne(HEADER_SELECT + " WHERE po.id = ? FOR UPDATE OF po", HEADER_MAPPER, id)
                .map(po -> po.withItems(findItems(po.id())));
    }

    public List<PurchaseOrderItem> findItems(long purchaseOrderId) {
        return jdbc.queryList(ITEM_SELECT, ITEM_MAPPER, purchaseOrderId);
    }

    public PageResult<PurchaseOrder> search(String keyword, Long supplierId, PurchaseOrderStatus status,
                                            LocalDateTime from, LocalDateTime to, int page, int size) {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> params = new ArrayList<>();

        if (keyword != null && !keyword.isBlank()) {
            String like = "%" + keyword.trim().toLowerCase() + "%";
            where.append(" AND (LOWER(po.po_code) LIKE ? OR LOWER(s.name) LIKE ? OR LOWER(e.full_name) LIKE ?)");
            params.add(like);
            params.add(like);
            params.add(like);
        }
        if (supplierId != null) {
            where.append(" AND po.supplier_id = ?");
            params.add(supplierId);
        }
        if (status != null) {
            where.append(" AND po.status = ?");
            params.add(status);
        }
        if (from != null) {
            where.append(" AND po.created_at >= ?");
            params.add(from);
        }
        if (to != null) {
            where.append(" AND po.created_at <= ?");
            params.add(to);
        }

        String countSql = """
                SELECT COUNT(*)
                FROM purchase_orders po
                JOIN suppliers s ON s.id = po.supplier_id
                JOIN employees e ON e.id = po.employee_id
                """ + where;
        long total = jdbc.queryForLong(countSql, params.toArray());

        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(size);
        pageParams.add(page * size);

        List<PurchaseOrder> items = jdbc.queryList(
                HEADER_SELECT + where + " ORDER BY po.created_at DESC, po.id DESC LIMIT ? OFFSET ?",
                HEADER_MAPPER,
                pageParams.toArray()
        );
        return new PageResult<>(items, total, page, size);
    }

    public String nextPoCode(LocalDate date) {
        String prefix = "PN-" + date.format(DATE_FMT) + "-";
        AtomicLong counter = dailyCounters.computeIfAbsent(prefix, p -> {
            long maxSuffix = jdbc.queryForLong(
                    "SELECT COALESCE(MAX(CAST(SUBSTRING_INDEX(po_code, '-', -1) AS UNSIGNED)), 0) " +
                            "FROM purchase_orders WHERE po_code LIKE ?",
                    p + "%"
            );
            return new AtomicLong(maxSuffix);
        });
        return String.format("%s%03d", prefix, counter.incrementAndGet());
    }

    public long createDraft(String poCode, long supplierId, long employeeId, BigDecimal totalAmount, String note) {
        String sql = """
                INSERT INTO purchase_orders (po_code, supplier_id, employee_id, total_amount, status, note)
                VALUES (?, ?, ?, ?, 'DRAFT', ?)
                """;
        return jdbc.insertAndReturnKey(sql, poCode, supplierId, employeeId, totalAmount, note);
    }

    public int updateDraftHeader(long poId, long supplierId, BigDecimal totalAmount, String note) {
        String sql = """
                UPDATE purchase_orders
                SET supplier_id = ?, total_amount = ?, note = ?
                WHERE id = ? AND status = 'DRAFT'
                """;
        return jdbc.update(sql, supplierId, totalAmount, note, poId);
    }

    public void deleteAllItems(long poId) {
        jdbc.update("DELETE FROM purchase_order_items WHERE purchase_order_id = ?", poId);
    }

    public long insertItem(long poId, long variantId, int quantity, BigDecimal importPrice, BigDecimal lineTotal) {
        String sql = """
                INSERT INTO purchase_order_items (purchase_order_id, variant_id, quantity, import_price, line_total)
                VALUES (?, ?, ?, ?, ?)
                """;
        return jdbc.insertAndReturnKey(sql, poId, variantId, quantity, importPrice, lineTotal);
    }

    public int markCompleted(long poId, LocalDateTime completedAt) {
        return jdbc.update(
                "UPDATE purchase_orders SET status = 'COMPLETED', completed_at = ? WHERE id = ? AND status = 'DRAFT'",
                completedAt, poId
        );
    }

    public int markCancelled(long poId, String note) {
        return jdbc.update(
                "UPDATE purchase_orders SET status = 'CANCELLED', note = ? WHERE id = ? AND status = 'DRAFT'",
                note, poId
        );
    }
}
