package com.loopy.shoestore.repository;

import com.loopy.shoestore.db.DataAccessException;
import com.loopy.shoestore.db.TransactionManager;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Thin Pure-JDBC query utility built on top of TransactionManager.
 * Enforces 100% PreparedStatement usage and automatic resource cleanup.
 */
public class JdbcHelper {

    private final TransactionManager txManager;

    public JdbcHelper(TransactionManager txManager) {
        this.txManager = txManager;
    }

    public <T> List<T> queryList(String sql, RowMapper<T> mapper, Object... params) {
        return txManager.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                bindParams(ps, params);
                try (ResultSet rs = ps.executeQuery()) {
                    List<T> results = new ArrayList<>();
                    while (rs.next()) {
                        results.add(mapper.map(rs));
                    }
                    return results;
                }
            }
        });
    }

    public <T> Optional<T> queryOne(String sql, RowMapper<T> mapper, Object... params) {
        return txManager.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                bindParams(ps, params);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(mapper.map(rs)) : Optional.empty();
                }
            }
        });
    }

    public long queryForLong(String sql, Object... params) {
        return txManager.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                bindParams(ps, params);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getLong(1) : 0L;
                }
            }
        });
    }

    public int update(String sql, Object... params) {
        return txManager.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                bindParams(ps, params);
                return ps.executeUpdate();
            }
        });
    }

    public long insertAndReturnKey(String sql, Object... params) {
        return txManager.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                bindParams(ps, params);
                int affected = ps.executeUpdate();
                if (affected == 0) {
                    throw new DataAccessException("Insert failed, no rows affected.");
                }
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (keys.next()) {
                        return keys.getLong(1);
                    }
                    throw new DataAccessException("Insert succeeded, but no generated key was returned.");
                }
            }
        });
    }

    public static LocalDateTime toLocalDateTime(Timestamp ts) {
        return ts == null ? null : ts.toLocalDateTime();
    }

    public static Long getNullableLong(ResultSet rs, String column) throws SQLException {
        long val = rs.getLong(column);
        return rs.wasNull() ? null : val;
    }

    private static void bindParams(PreparedStatement ps, Object... params) throws SQLException {
        if (params == null) {
            return;
        }
        for (int i = 0; i < params.length; i++) {
            int idx = i + 1;
            Object param = params[i];
            if (param == null) {
                ps.setNull(idx, Types.NULL);
            } else if (param instanceof String s) {
                ps.setString(idx, s);
            } else if (param instanceof Integer n) {
                ps.setInt(idx, n);
            } else if (param instanceof Long l) {
                ps.setLong(idx, l);
            } else if (param instanceof Boolean b) {
                ps.setBoolean(idx, b);
            } else if (param instanceof BigDecimal bd) {
                ps.setBigDecimal(idx, bd);
            } else if (param instanceof LocalDateTime ldt) {
                ps.setTimestamp(idx, Timestamp.valueOf(ldt));
            } else if (param instanceof Enum<?> e) {
                ps.setString(idx, e.name());
            } else {
                ps.setObject(idx, param);
            }
        }
    }
}
