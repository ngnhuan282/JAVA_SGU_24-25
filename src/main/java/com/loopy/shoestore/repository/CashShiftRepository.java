package com.loopy.shoestore.repository;

import com.loopy.shoestore.common.PageResult;
import com.loopy.shoestore.domain.CashShift;
import com.loopy.shoestore.domain.ShiftStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

public class CashShiftRepository {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private static final String BASE_SELECT = """
            SELECT s.id, s.shift_code, s.employee_id, e.code AS employee_code, e.full_name AS employee_name,
                   s.opening_cash, s.expected_cash, s.actual_cash, s.variance,
                   s.status, s.opened_at, s.closed_at, s.note
            FROM cash_shifts s
            JOIN employees e ON e.id = s.employee_id
            """;

    private static final RowMapper<CashShift> MAPPER = rs -> new CashShift(
            rs.getLong("id"),
            rs.getString("shift_code"),
            rs.getLong("employee_id"),
            rs.getString("employee_code"),
            rs.getString("employee_name"),
            rs.getBigDecimal("opening_cash"),
            rs.getBigDecimal("expected_cash"),
            rs.getBigDecimal("actual_cash"),
            rs.getBigDecimal("variance"),
            ShiftStatus.valueOf(rs.getString("status")),
            JdbcHelper.toLocalDateTime(rs.getTimestamp("opened_at")),
            JdbcHelper.toLocalDateTime(rs.getTimestamp("closed_at")),
            rs.getString("note")
    );

    public record ShiftOrderAggregates(
            int completedOrders,
            int cancelledOrders,
            BigDecimal cashSales,
            BigDecimal bankTransferSales,
            BigDecimal cardSales
    ) {
    }

    private final JdbcHelper jdbc;
    private final ConcurrentHashMap<String, AtomicLong> dailyCounters = new ConcurrentHashMap<>();

    public CashShiftRepository(JdbcHelper jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<CashShift> findById(long id) {
        return jdbc.queryOne(BASE_SELECT + " WHERE s.id = ?", MAPPER, id);
    }

    public Optional<CashShift> findByIdForUpdate(long id) {
        return jdbc.queryOne(BASE_SELECT + " WHERE s.id = ? FOR UPDATE OF s", MAPPER, id);
    }

    public Optional<CashShift> findOpenByEmployeeId(long employeeId) {
        return jdbc.queryOne(
                BASE_SELECT + " WHERE s.employee_id = ? AND s.status = 'OPEN' ORDER BY s.opened_at DESC LIMIT 1",
                MAPPER,
                employeeId
        );
    }

    public PageResult<CashShift> search(Long employeeId, ShiftStatus status,
                                        LocalDateTime from, LocalDateTime to, int page, int size) {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> params = new ArrayList<>();

        if (employeeId != null) {
            where.append(" AND s.employee_id = ?");
            params.add(employeeId);
        }
        if (status != null) {
            where.append(" AND s.status = ?");
            params.add(status);
        }
        if (from != null) {
            where.append(" AND s.opened_at >= ?");
            params.add(from);
        }
        if (to != null) {
            where.append(" AND s.opened_at <= ?");
            params.add(to);
        }

        long total = jdbc.queryForLong("SELECT COUNT(*) FROM cash_shifts s" + where, params.toArray());

        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(size);
        pageParams.add(page * size);

        List<CashShift> items = jdbc.queryList(
                BASE_SELECT + where + " ORDER BY s.opened_at DESC, s.id DESC LIMIT ? OFFSET ?",
                MAPPER,
                pageParams.toArray()
        );
        return new PageResult<>(items, total, page, size);
    }

    public String nextShiftCode(LocalDate date) {
        String prefix = "CA-" + date.format(DATE_FMT) + "-";
        AtomicLong counter = dailyCounters.computeIfAbsent(prefix, p -> {
            long maxSuffix = jdbc.queryForLong(
                    "SELECT COALESCE(MAX(CAST(SUBSTRING_INDEX(shift_code, '-', -1) AS UNSIGNED)), 0) " +
                            "FROM cash_shifts WHERE shift_code LIKE ?",
                    p + "%"
            );
            return new AtomicLong(maxSuffix);
        });
        return String.format("%s%03d", prefix, counter.incrementAndGet());
    }

    public long create(String shiftCode, long employeeId, BigDecimal openingCash, LocalDateTime openedAt, String note) {
        String sql = """
                INSERT INTO cash_shifts (shift_code, employee_id, opening_cash, status, opened_at, note)
                VALUES (?, ?, ?, 'OPEN', ?, ?)
                """;
        return jdbc.insertAndReturnKey(sql, shiftCode, employeeId, openingCash, openedAt, note);
    }

    public int closeShift(long shiftId, BigDecimal expectedCash, BigDecimal actualCash,
                          BigDecimal variance, LocalDateTime closedAt, String note) {
        String sql = """
                UPDATE cash_shifts
                SET expected_cash = ?, actual_cash = ?, variance = ?, status = 'CLOSED', closed_at = ?, note = ?
                WHERE id = ? AND status = 'OPEN'
                """;
        return jdbc.update(sql, expectedCash, actualCash, variance, closedAt, note, shiftId);
    }

    public ShiftOrderAggregates summarizeOrdersForShift(long shiftId) {
        String sql = """
                SELECT
                    COALESCE(SUM(CASE WHEN status = 'COMPLETED' THEN 1 ELSE 0 END), 0) AS completed_orders,
                    COALESCE(SUM(CASE WHEN status = 'CANCELLED' THEN 1 ELSE 0 END), 0) AS cancelled_orders,
                    COALESCE(SUM(CASE WHEN status = 'COMPLETED' AND payment_method = 'CASH' THEN total_amount ELSE 0 END), 0.00) AS cash_sales,
                    COALESCE(SUM(CASE WHEN status = 'COMPLETED' AND payment_method = 'BANK_TRANSFER' THEN total_amount ELSE 0 END), 0.00) AS bank_sales,
                    COALESCE(SUM(CASE WHEN status = 'COMPLETED' AND payment_method = 'CARD' THEN total_amount ELSE 0 END), 0.00) AS card_sales
                FROM orders
                WHERE shift_id = ?
                """;
        return jdbc.queryOne(sql, rs -> new ShiftOrderAggregates(
                rs.getInt("completed_orders"),
                rs.getInt("cancelled_orders"),
                rs.getBigDecimal("cash_sales"),
                rs.getBigDecimal("bank_sales"),
                rs.getBigDecimal("card_sales")
        ), shiftId).orElse(new ShiftOrderAggregates(0, 0, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO));
    }
}
