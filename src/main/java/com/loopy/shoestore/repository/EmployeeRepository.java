package com.loopy.shoestore.repository;

import com.loopy.shoestore.domain.Employee;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class EmployeeRepository {

    private static final String BASE_SELECT = """
            SELECT id, code, full_name, phone, email, base_salary, is_active, created_at, updated_at
            FROM employees
            """;

    private static final RowMapper<Employee> MAPPER = rs -> new Employee(
            rs.getLong("id"),
            rs.getString("code"),
            rs.getString("full_name"),
            rs.getString("phone"),
            rs.getString("email"),
            rs.getBigDecimal("base_salary"),
            rs.getBoolean("is_active"),
            JdbcHelper.toLocalDateTime(rs.getTimestamp("created_at")),
            JdbcHelper.toLocalDateTime(rs.getTimestamp("updated_at"))
    );

    private final JdbcHelper jdbc;

    public EmployeeRepository(JdbcHelper jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Employee> findById(long id) {
        return jdbc.queryOne(BASE_SELECT + " WHERE id = ?", MAPPER, id);
    }

    public Optional<Employee> findByCode(String code) {
        return jdbc.queryOne(BASE_SELECT + " WHERE code = ?", MAPPER, code);
    }

    public Optional<Employee> findByPhone(String phone) {
        return jdbc.queryOne(BASE_SELECT + " WHERE phone = ?", MAPPER, phone);
    }

    public Optional<Employee> findByEmailIgnoreCase(String email) {
        return jdbc.queryOne(BASE_SELECT + " WHERE LOWER(email) = LOWER(?)", MAPPER, email);
    }

    public List<Employee> search(String keyword, boolean activeOnly) {
        StringBuilder sql = new StringBuilder(BASE_SELECT + " WHERE 1=1");
        List<Object> params = new ArrayList<>();
        if (activeOnly) {
            sql.append(" AND is_active = TRUE");
        }
        if (keyword != null && !keyword.isBlank()) {
            String like = "%" + keyword.trim().toLowerCase() + "%";
            sql.append(" AND (LOWER(code) LIKE ? OR LOWER(full_name) LIKE ? OR phone LIKE ?)");
            params.add(like);
            params.add(like);
            params.add(like);
        }
        sql.append(" ORDER BY id ASC");
        return jdbc.queryList(sql.toString(), MAPPER, params.toArray());
    }

    public String nextEmployeeCode() {
        long nextNum = jdbc.queryForLong(
                "SELECT COALESCE(MAX(CAST(SUBSTRING(code, 3) AS UNSIGNED)), 0) + 1 FROM employees WHERE code REGEXP '^NV[0-9]+$'"
        );
        return String.format("NV%03d", nextNum);
    }

    public long create(String code, String fullName, String phone, String email, BigDecimal baseSalary) {
        String sql = "INSERT INTO employees (code, full_name, phone, email, base_salary) VALUES (?, ?, ?, ?, ?)";
        return jdbc.insertAndReturnKey(sql, code, fullName, phone, email, baseSalary);
    }

    public int update(long id, String fullName, String phone, String email, BigDecimal baseSalary, boolean active) {
        String sql = """
                UPDATE employees
                SET full_name = ?, phone = ?, email = ?, base_salary = ?, is_active = ?
                WHERE id = ?
                """;
        return jdbc.update(sql, fullName, phone, email, baseSalary, active, id);
    }

    public int setActive(long id, boolean active) {
        return jdbc.update("UPDATE employees SET is_active = ? WHERE id = ?", active, id);
    }

    public boolean isReferenced(long id) {
        long refs = jdbc.queryForLong(
                """
                SELECT (SELECT COUNT(*) FROM accounts WHERE employee_id = ?)
                     + (SELECT COUNT(*) FROM orders WHERE employee_id = ?)
                     + (SELECT COUNT(*) FROM purchase_orders WHERE employee_id = ?)
                     + (SELECT COUNT(*) FROM cash_shifts WHERE employee_id = ?)
                     + (SELECT COUNT(*) FROM stock_movements WHERE created_by = ?)
                """,
                id, id, id, id, id
        );
        return refs > 0;
    }

    public int deleteById(long id) {
        return jdbc.update("DELETE FROM employees WHERE id = ?", id);
    }
}
