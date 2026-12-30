package com.loopy.shoestore.repository;

import com.loopy.shoestore.common.PageResult;
import com.loopy.shoestore.domain.Order;
import com.loopy.shoestore.domain.OrderItem;
import com.loopy.shoestore.domain.OrderStatus;
import com.loopy.shoestore.domain.PaymentMethod;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

public class OrderRepository {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private static final String HEADER_SELECT = """
            SELECT o.id, o.order_code, o.shift_id,
                   o.customer_id, c.code AS customer_code, c.full_name AS customer_name,
                   o.employee_id, e.code AS employee_code, e.full_name AS employee_name,
                   o.promotion_id, p.code AS promotion_code,
                   o.subtotal, o.discount_amount, o.total_amount,
                   o.payment_method, o.cash_received, o.change_amount,
                   o.status, o.note, o.created_at, o.updated_at
            FROM orders o
            JOIN employees e ON e.id = o.employee_id
            LEFT JOIN customers c ON c.id = o.customer_id
            LEFT JOIN promotions p ON p.id = o.promotion_id
            """;

    private static final String ITEM_SELECT = """
            SELECT oi.id, oi.order_id, oi.variant_id,
                   v.sku, pr.name AS product_name, v.color, v.size,
                   oi.quantity, oi.unit_price, oi.cost_price_snapshot, oi.discount_amount, oi.line_total
            FROM order_items oi
            JOIN product_variants v ON v.id = oi.variant_id
            JOIN products pr ON pr.id = v.product_id
            WHERE oi.order_id = ?
            ORDER BY oi.id ASC
            """;

    private static final RowMapper<Order> HEADER_MAPPER = rs -> new Order(
            rs.getLong("id"),
            rs.getString("order_code"),
            JdbcHelper.getNullableLong(rs, "shift_id"),
            JdbcHelper.getNullableLong(rs, "customer_id"),
            rs.getString("customer_code"),
            rs.getString("customer_name"),
            rs.getLong("employee_id"),
            rs.getString("employee_code"),
            rs.getString("employee_name"),
            JdbcHelper.getNullableLong(rs, "promotion_id"),
            rs.getString("promotion_code"),
            rs.getBigDecimal("subtotal"),
            rs.getBigDecimal("discount_amount"),
            rs.getBigDecimal("total_amount"),
            PaymentMethod.valueOf(rs.getString("payment_method")),
            rs.getBigDecimal("cash_received"),
            rs.getBigDecimal("change_amount"),
            OrderStatus.valueOf(rs.getString("status")),
            rs.getString("note"),
            JdbcHelper.toLocalDateTime(rs.getTimestamp("created_at")),
            JdbcHelper.toLocalDateTime(rs.getTimestamp("updated_at")),
            List.of()
    );

    private static final RowMapper<OrderItem> ITEM_MAPPER = rs -> new OrderItem(
            rs.getLong("id"),
            rs.getLong("order_id"),
            rs.getLong("variant_id"),
            rs.getString("sku"),
            rs.getString("product_name"),
            rs.getString("color"),
            rs.getInt("size"),
            rs.getInt("quantity"),
            rs.getBigDecimal("unit_price"),
            rs.getBigDecimal("cost_price_snapshot"),
            rs.getBigDecimal("discount_amount"),
            rs.getBigDecimal("line_total")
    );

    private final JdbcHelper jdbc;
    private final ConcurrentHashMap<String, AtomicLong> dailyCounters = new ConcurrentHashMap<>();

    public OrderRepository(JdbcHelper jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Order> findById(long id) {
        return jdbc.queryOne(HEADER_SELECT + " WHERE o.id = ?", HEADER_MAPPER, id)
                .map(order -> order.withItems(findItemsByOrderId(order.id())));
    }

    public Optional<Order> findByIdForUpdate(long id) {
        return jdbc.queryOne(HEADER_SELECT + " WHERE o.id = ? FOR UPDATE OF o", HEADER_MAPPER, id)
                .map(order -> order.withItems(findItemsByOrderId(order.id())));
    }

    public Optional<Order> findByCode(String orderCode) {
        return jdbc.queryOne(HEADER_SELECT + " WHERE o.order_code = ?", HEADER_MAPPER, orderCode)
                .map(order -> order.withItems(findItemsByOrderId(order.id())));
    }

    public List<OrderItem> findItemsByOrderId(long orderId) {
        return jdbc.queryList(ITEM_SELECT, ITEM_MAPPER, orderId);
    }

    public List<Order> findByCustomerId(long customerId) {
        return jdbc.queryList(
                HEADER_SELECT + " WHERE o.customer_id = ? ORDER BY o.created_at DESC, o.id DESC",
                HEADER_MAPPER,
                customerId
        );
    }

    public PageResult<Order> search(String keyword, OrderStatus status, PaymentMethod paymentMethod,
                                    LocalDateTime from, LocalDateTime to, int page, int size) {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> params = new ArrayList<>();

        if (keyword != null && !keyword.isBlank()) {
            String like = "%" + keyword.trim().toLowerCase() + "%";
            where.append(" AND (LOWER(o.order_code) LIKE ? OR LOWER(COALESCE(c.full_name, '')) LIKE ? OR COALESCE(c.phone, '') LIKE ? OR LOWER(e.full_name) LIKE ?)");
            params.add(like);
            params.add(like);
            params.add(like);
            params.add(like);
        }
        if (status != null) {
            where.append(" AND o.status = ?");
            params.add(status);
        }
        if (paymentMethod != null) {
            where.append(" AND o.payment_method = ?");
            params.add(paymentMethod);
        }
        if (from != null) {
            where.append(" AND o.created_at >= ?");
            params.add(from);
        }
        if (to != null) {
            where.append(" AND o.created_at <= ?");
            params.add(to);
        }

        String countSql = """
                SELECT COUNT(*)
                FROM orders o
                JOIN employees e ON e.id = o.employee_id
                LEFT JOIN customers c ON c.id = o.customer_id
                """ + where;
        long total = jdbc.queryForLong(countSql, params.toArray());

        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(size);
        pageParams.add(page * size);

        List<Order> items = jdbc.queryList(
                HEADER_SELECT + where + " ORDER BY o.created_at DESC, o.id DESC LIMIT ? OFFSET ?",
                HEADER_MAPPER,
                pageParams.toArray()
        );
        return new PageResult<>(items, total, page, size);
    }

    /**
     * Thread-safe sequential daily order code generator (HD-YYYYMMDD-001).
     */
    public String nextOrderCode(LocalDate date) {
        String prefix = "HD-" + date.format(DATE_FMT) + "-";
        AtomicLong counter = dailyCounters.computeIfAbsent(prefix, p -> {
            long maxSuffix = jdbc.queryForLong(
                    "SELECT COALESCE(MAX(CAST(SUBSTRING_INDEX(order_code, '-', -1) AS UNSIGNED)), 0) " +
                            "FROM orders WHERE order_code LIKE ?",
                    p + "%"
            );
            return new AtomicLong(maxSuffix);
        });
        return String.format("%s%03d", prefix, counter.incrementAndGet());
    }

    public long createOrder(String orderCode, Long shiftId, Long customerId, long employeeId, Long promotionId,
                            BigDecimal subtotal, BigDecimal discountAmount, BigDecimal totalAmount,
                            PaymentMethod paymentMethod, BigDecimal cashReceived, BigDecimal changeAmount,
                            String note, LocalDateTime createdAt) {
        String sql = """
                INSERT INTO orders
                    (order_code, shift_id, customer_id, employee_id, promotion_id,
                     subtotal, discount_amount, total_amount, payment_method,
                     cash_received, change_amount, status, note, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'COMPLETED', ?, ?)
                """;
        return jdbc.insertAndReturnKey(
                sql, orderCode, shiftId, customerId, employeeId, promotionId,
                subtotal, discountAmount, totalAmount, paymentMethod,
                cashReceived, changeAmount, note, createdAt
        );
    }

    public long insertOrderItem(long orderId, long variantId, int quantity, BigDecimal unitPrice,
                                BigDecimal costPriceSnapshot, BigDecimal discountAmount, BigDecimal lineTotal) {
        String sql = """
                INSERT INTO order_items
                    (order_id, variant_id, quantity, unit_price, cost_price_snapshot, discount_amount, line_total)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """;
        return jdbc.insertAndReturnKey(
                sql, orderId, variantId, quantity, unitPrice, costPriceSnapshot, discountAmount, lineTotal
        );
    }

    public int updateOrderStatus(long orderId, OrderStatus status, String note) {
        return jdbc.update("UPDATE orders SET status = ?, note = ? WHERE id = ?", status, note, orderId);
    }

    public int swapOrderItemVariant(long orderItemId, long newVariantId, BigDecimal newCostPriceSnapshot) {
        return jdbc.update(
                "UPDATE order_items SET variant_id = ?, cost_price_snapshot = ? WHERE id = ?",
                newVariantId, newCostPriceSnapshot, orderItemId
        );
    }

    public int updateOrderItemAmounts(long orderItemId, int newQuantity, BigDecimal newDiscountAmount, BigDecimal newLineTotal) {
        return jdbc.update(
                "UPDATE order_items SET quantity = ?, discount_amount = ?, line_total = ? WHERE id = ?",
                newQuantity, newDiscountAmount, newLineTotal, orderItemId
        );
    }

    public int deleteOrderItem(long orderItemId) {
        return jdbc.update("DELETE FROM order_items WHERE id = ?", orderItemId);
    }
}
