package com.loopy.shoestore.repository;

import com.loopy.shoestore.domain.Account;
import com.loopy.shoestore.domain.Role;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public class AccountRepository {

    private static final String BASE_SELECT = """
            SELECT a.id, a.employee_id, e.code AS employee_code, e.full_name AS employee_full_name,
                   e.is_active AS employee_active, a.username, a.password_hash, a.role,
                   a.permission_group_id, pg.name AS permission_group_name,
                   a.failed_attempts, a.locked_until, a.is_active, a.last_login_at,
                   a.created_at, a.updated_at
            FROM accounts a
            JOIN employees e ON e.id = a.employee_id
            LEFT JOIN permission_groups pg ON pg.id = a.permission_group_id
            """;

    private static final RowMapper<Account> MAPPER = rs -> new Account(
            rs.getLong("id"),
            rs.getLong("employee_id"),
            rs.getString("employee_code"),
            rs.getString("employee_full_name"),
            rs.getBoolean("employee_active"),
            rs.getString("username"),
            rs.getString("password_hash"),
            Role.valueOf(rs.getString("role")),
            rs.getInt("failed_attempts"),
            JdbcHelper.toLocalDateTime(rs.getTimestamp("locked_until")),
            rs.getBoolean("is_active"),
            JdbcHelper.toLocalDateTime(rs.getTimestamp("last_login_at")),
            JdbcHelper.toLocalDateTime(rs.getTimestamp("created_at")),
            JdbcHelper.toLocalDateTime(rs.getTimestamp("updated_at")),
            JdbcHelper.getNullableLong(rs, "permission_group_id"),
            rs.getString("permission_group_name")
    );

    private final JdbcHelper jdbc;

    public AccountRepository(JdbcHelper jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Account> findById(long id) {
        return jdbc.queryOne(BASE_SELECT + " WHERE a.id = ?", MAPPER, id);
    }

    public Optional<Account> findByUsername(String username) {
        return jdbc.queryOne(BASE_SELECT + " WHERE LOWER(a.username) = LOWER(?)", MAPPER, username);
    }

    public Optional<Account> findByEmployeeId(long employeeId) {
        return jdbc.queryOne(BASE_SELECT + " WHERE a.employee_id = ?", MAPPER, employeeId);
    }

    public List<Account> findAll() {
        return jdbc.queryList(BASE_SELECT + " ORDER BY a.id ASC", MAPPER);
    }

    public long create(long employeeId, String username, String passwordHash, Role role) {
        return create(employeeId, username, passwordHash, role, null);
    }

    public long create(long employeeId, String username, String passwordHash, Role role, Long permissionGroupId) {
        String sql = "INSERT INTO accounts (employee_id, username, password_hash, role, permission_group_id) VALUES (?, ?, ?, ?, ?)";
        return jdbc.insertAndReturnKey(sql, employeeId, username, passwordHash, role, permissionGroupId);
    }

    public int updateRoleAndActive(long id, Role role, boolean active) {
        return jdbc.update("UPDATE accounts SET role = ?, is_active = ? WHERE id = ?", role, active, id);
    }

    public int updateRoleGroupAndActive(long id, Role role, Long permissionGroupId, boolean active) {
        return jdbc.update(
                "UPDATE accounts SET role = ?, permission_group_id = ?, is_active = ? WHERE id = ?",
                role, permissionGroupId, active, id
        );
    }

    public int updatePasswordHash(long id, String passwordHash) {
        return jdbc.update("UPDATE accounts SET password_hash = ? WHERE id = ?", passwordHash, id);
    }

    public int recordLoginSuccess(long id, LocalDateTime loginTime) {
        return jdbc.update(
                "UPDATE accounts SET failed_attempts = 0, locked_until = NULL, last_login_at = ? WHERE id = ?",
                loginTime, id
        );
    }

    public int recordLoginFailure(long id, int failedAttempts, LocalDateTime lockedUntil) {
        return jdbc.update(
                "UPDATE accounts SET failed_attempts = ?, locked_until = ? WHERE id = ?",
                failedAttempts, lockedUntil, id
        );
    }

    public int unlockAccount(long id) {
        return jdbc.update("UPDATE accounts SET failed_attempts = 0, locked_until = NULL WHERE id = ?", id);
    }

    public int setActive(long id, boolean active) {
        return jdbc.update("UPDATE accounts SET is_active = ? WHERE id = ?", active, id);
    }

    public boolean isReferenced(long id) {
        return jdbc.queryForLong("SELECT COUNT(*) FROM audit_logs WHERE actor_id = ?", id) > 0;
    }

    public int deleteById(long id) {
        return jdbc.update("DELETE FROM accounts WHERE id = ?", id);
    }
}
