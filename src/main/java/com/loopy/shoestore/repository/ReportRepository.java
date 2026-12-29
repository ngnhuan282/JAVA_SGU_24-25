package com.loopy.shoestore.repository;

import com.loopy.shoestore.domain.DashboardKpi;
import com.loopy.shoestore.domain.RevenuePoint;
import com.loopy.shoestore.domain.TopSellingProduct;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Read-optimized analytical SQL queries using CTEs and index-friendly date predicates.
 * Eliminates legacy Cartesian-product join bugs and computes true Gross Profit from cost_price_snapshot.
 */
public class ReportRepository {

    private static final DateTimeFormatter DAY_LABEL_FMT = DateTimeFormatter.ofPattern("dd/MM");

    private final JdbcHelper jdbc;

    public ReportRepository(JdbcHelper jdbc) {
        this.jdbc = jdbc;
    }

    public DashboardKpi getDashboardKpi(LocalDate today) {
        LocalDateTime dayStart = today.atStartOfDay();
        LocalDateTime dayEnd = today.plusDays(1).atStartOfDay();
        LocalDateTime monthStart = today.withDayOfMonth(1).atStartOfDay();
        LocalDateTime monthEnd = today.withDayOfMonth(1).plusMonths(1).atStartOfDay();

        String sql = """
                SELECT
                    (SELECT COALESCE(SUM(total_amount), 0.00) FROM orders
                      WHERE status = 'COMPLETED' AND created_at >= ? AND created_at < ?) AS today_revenue,
                    (SELECT COUNT(*) FROM orders
                      WHERE status = 'COMPLETED' AND created_at >= ? AND created_at < ?) AS today_orders,
                    (SELECT COALESCE(SUM(total_amount), 0.00) FROM orders
                      WHERE status = 'COMPLETED' AND created_at >= ? AND created_at < ?) AS month_revenue,
                    (SELECT COALESCE(SUM(oi.quantity * oi.cost_price_snapshot), 0.00)
                      FROM orders o JOIN order_items oi ON oi.order_id = o.id
                      WHERE o.status = 'COMPLETED' AND o.created_at >= ? AND o.created_at < ?) AS month_cogs,
                    (SELECT COUNT(*) FROM orders
                      WHERE status = 'COMPLETED' AND created_at >= ? AND created_at < ?) AS month_orders,
                    (SELECT COUNT(*) FROM product_variants v JOIN products p ON p.id = v.product_id
                      WHERE v.is_active = TRUE AND p.is_active = TRUE) AS active_skus,
                    (SELECT COALESCE(SUM(v.stock_quantity), 0) FROM product_variants v JOIN products p ON p.id = v.product_id
                      WHERE v.is_active = TRUE AND p.is_active = TRUE) AS total_stock_units,
                    (SELECT COALESCE(SUM(v.stock_quantity * v.cost_price), 0.00) FROM product_variants v JOIN products p ON p.id = v.product_id
                      WHERE v.is_active = TRUE AND p.is_active = TRUE) AS inventory_cost_value,
                    (SELECT COUNT(*) FROM product_variants v JOIN products p ON p.id = v.product_id
                      WHERE v.is_active = TRUE AND p.is_active = TRUE AND v.stock_quantity <= v.min_stock_threshold) AS low_stock_skus,
                    (SELECT COUNT(*) FROM customers WHERE is_active = TRUE) AS active_customers,
                    (SELECT COUNT(*) FROM employees WHERE is_active = TRUE) AS active_employees
                """;

        return jdbc.queryOne(sql, rs -> {
            BigDecimal monthRev = rs.getBigDecimal("month_revenue");
            BigDecimal monthCogs = rs.getBigDecimal("month_cogs");
            return new DashboardKpi(
                    rs.getBigDecimal("today_revenue"),
                    rs.getInt("today_orders"),
                    monthRev,
                    monthRev.subtract(monthCogs),
                    rs.getInt("month_orders"),
                    rs.getInt("active_skus"),
                    rs.getInt("total_stock_units"),
                    rs.getBigDecimal("inventory_cost_value"),
                    rs.getInt("low_stock_skus"),
                    rs.getInt("active_customers"),
                    rs.getInt("active_employees")
            );
        }, dayStart, dayEnd, dayStart, dayEnd, monthStart, monthEnd, monthStart, monthEnd, monthStart, monthEnd)
                .orElseThrow();
    }

    public List<RevenuePoint> getDailyRevenue(LocalDate from, LocalDate to) {
        LocalDateTime startTs = from.atStartOfDay();
        LocalDateTime endTs = to.plusDays(1).atStartOfDay();

        String sql = """
                WITH RECURSIVE dates AS (
                    SELECT CAST(? AS DATE) AS dt
                    UNION ALL
                    SELECT DATE_ADD(dt, INTERVAL 1 DAY) FROM dates WHERE dt < CAST(? AS DATE)
                ),
                sales_agg AS (
                    SELECT DATE(o.created_at) AS dt,
                           COUNT(*) AS order_count,
                           COALESCE(SUM(o.total_amount), 0.00) AS revenue
                    FROM orders o
                    WHERE o.status = 'COMPLETED'
                      AND o.created_at >= ? AND o.created_at < ?
                    GROUP BY DATE(o.created_at)
                ),
                cogs_agg AS (
                    SELECT DATE(o.created_at) AS dt,
                           COALESCE(SUM(oi.quantity * oi.cost_price_snapshot), 0.00) AS cogs
                    FROM orders o
                    JOIN order_items oi ON oi.order_id = o.id
                    WHERE o.status = 'COMPLETED'
                      AND o.created_at >= ? AND o.created_at < ?
                    GROUP BY DATE(o.created_at)
                ),
                po_agg AS (
                    SELECT DATE(po.completed_at) AS dt,
                           COALESCE(SUM(po.total_amount), 0.00) AS import_expense
                    FROM purchase_orders po
                    WHERE po.status = 'COMPLETED'
                      AND po.completed_at >= ? AND po.completed_at < ?
                    GROUP BY DATE(po.completed_at)
                )
                SELECT d.dt,
                       COALESCE(s.revenue, 0.00) AS revenue,
                       COALESCE(c.cogs, 0.00) AS cogs,
                       COALESCE(s.revenue, 0.00) - COALESCE(c.cogs, 0.00) AS gross_profit,
                       COALESCE(p.import_expense, 0.00) AS import_expense,
                       COALESCE(s.order_count, 0) AS order_count
                FROM dates d
                LEFT JOIN sales_agg s ON s.dt = d.dt
                LEFT JOIN cogs_agg c ON c.dt = d.dt
                LEFT JOIN po_agg p ON p.dt = d.dt
                ORDER BY d.dt ASC
                """;

        return jdbc.queryList(
                sql,
                rs -> new RevenuePoint(
                        rs.getDate("dt").toLocalDate().format(DAY_LABEL_FMT),
                        rs.getBigDecimal("revenue"),
                        rs.getBigDecimal("cogs"),
                        rs.getBigDecimal("gross_profit"),
                        rs.getBigDecimal("import_expense"),
                        rs.getInt("order_count")
                ),
                from.toString(), to.toString(),
                startTs, endTs,
                startTs, endTs,
                startTs, endTs
        );
    }

    public List<RevenuePoint> getMonthlyRevenue(int year) {
        LocalDateTime yearStart = LocalDate.of(year, 1, 1).atStartOfDay();
        LocalDateTime yearEnd = LocalDate.of(year + 1, 1, 1).atStartOfDay();

        String sql = """
                WITH RECURSIVE months AS (
                    SELECT 1 AS m
                    UNION ALL
                    SELECT m + 1 FROM months WHERE m < 12
                ),
                sales_agg AS (
                    SELECT MONTH(o.created_at) AS m,
                           COUNT(*) AS order_count,
                           COALESCE(SUM(o.total_amount), 0.00) AS revenue
                    FROM orders o
                    WHERE o.status = 'COMPLETED'
                      AND o.created_at >= ? AND o.created_at < ?
                    GROUP BY MONTH(o.created_at)
                ),
                cogs_agg AS (
                    SELECT MONTH(o.created_at) AS m,
                           COALESCE(SUM(oi.quantity * oi.cost_price_snapshot), 0.00) AS cogs
                    FROM orders o
                    JOIN order_items oi ON oi.order_id = o.id
                    WHERE o.status = 'COMPLETED'
                      AND o.created_at >= ? AND o.created_at < ?
                    GROUP BY MONTH(o.created_at)
                ),
                po_agg AS (
                    SELECT MONTH(po.completed_at) AS m,
                           COALESCE(SUM(po.total_amount), 0.00) AS import_expense
                    FROM purchase_orders po
                    WHERE po.status = 'COMPLETED'
                      AND po.completed_at >= ? AND po.completed_at < ?
                    GROUP BY MONTH(po.completed_at)
                )
                SELECT ms.m,
                       COALESCE(s.revenue, 0.00) AS revenue,
                       COALESCE(c.cogs, 0.00) AS cogs,
                       COALESCE(s.revenue, 0.00) - COALESCE(c.cogs, 0.00) AS gross_profit,
                       COALESCE(p.import_expense, 0.00) AS import_expense,
                       COALESCE(s.order_count, 0) AS order_count
                FROM months ms
                LEFT JOIN sales_agg s ON s.m = ms.m
                LEFT JOIN cogs_agg c ON c.m = ms.m
                LEFT JOIN po_agg p ON p.m = ms.m
                ORDER BY ms.m ASC
                """;

        return jdbc.queryList(
                sql,
                rs -> new RevenuePoint(
                        "T" + rs.getInt("m"),
                        rs.getBigDecimal("revenue"),
                        rs.getBigDecimal("cogs"),
                        rs.getBigDecimal("gross_profit"),
                        rs.getBigDecimal("import_expense"),
                        rs.getInt("order_count")
                ),
                yearStart, yearEnd,
                yearStart, yearEnd,
                yearStart, yearEnd
        );
    }

    public List<TopSellingProduct> getTopSellingProducts(LocalDate from, LocalDate to, int limit) {
        LocalDateTime startTs = from.atStartOfDay();
        LocalDateTime endTs = to.plusDays(1).atStartOfDay();

        String sql = """
                SELECT p.id AS product_id,
                       p.code AS product_code,
                       p.name AS product_name,
                       b.name AS brand_name,
                       SUM(oi.quantity) AS units_sold,
                       COALESCE(SUM(oi.line_total), 0.00) AS revenue,
                       COALESCE(SUM(oi.line_total - oi.quantity * oi.cost_price_snapshot), 0.00) AS gross_profit
                FROM order_items oi
                JOIN orders o ON o.id = oi.order_id
                JOIN product_variants v ON v.id = oi.variant_id
                JOIN products p ON p.id = v.product_id
                JOIN brands b ON b.id = p.brand_id
                WHERE o.status = 'COMPLETED'
                  AND o.created_at >= ? AND o.created_at < ?
                GROUP BY p.id, p.code, p.name, b.name
                ORDER BY units_sold DESC, revenue DESC
                LIMIT ?
                """;

        return jdbc.queryList(sql, rs -> new TopSellingProduct(
                rs.getLong("product_id"),
                rs.getString("product_code"),
                rs.getString("product_name"),
                rs.getString("brand_name"),
                rs.getInt("units_sold"),
                rs.getBigDecimal("revenue"),
                rs.getBigDecimal("gross_profit")
        ), startTs, endTs, limit);
    }

    public List<Integer> getAvailableYears() {
        String sql = """
                SELECT DISTINCT yr FROM (
                    SELECT YEAR(created_at) AS yr FROM orders
                    UNION
                    SELECT YEAR(created_at) AS yr FROM purchase_orders
                    UNION
                    SELECT YEAR(CURDATE()) AS yr
                ) years
                ORDER BY yr DESC
                """;
        return jdbc.queryList(sql, rs -> rs.getInt("yr"));
    }
}
