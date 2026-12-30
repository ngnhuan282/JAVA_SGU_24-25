package com.loopy.shoestore.repository;

import com.loopy.shoestore.common.PageResult;
import com.loopy.shoestore.domain.Supplier;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class SupplierRepository {

    private static final String BASE_SELECT = """
            SELECT id, code, name, phone, address, is_active, created_at, updated_at
            FROM suppliers
            """;

    private static final RowMapper<Supplier> MAPPER = rs -> new Supplier(
            rs.getLong("id"),
            rs.getString("code"),
            rs.getString("name"),
            rs.getString("phone"),
            rs.getString("address"),
            rs.getBoolean("is_active"),
            JdbcHelper.toLocalDateTime(rs.getTimestamp("created_at")),
            JdbcHelper.toLocalDateTime(rs.getTimestamp("updated_at"))
    );

    private final JdbcHelper jdbc;

    public SupplierRepository(JdbcHelper jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Supplier> findById(long id) {
        return jdbc.queryOne(BASE_SELECT + " WHERE id = ?", MAPPER, id);
    }

    public Optional<Supplier> findByCode(String code) {
        return jdbc.queryOne(BASE_SELECT + " WHERE code = ?", MAPPER, code);
    }

    public Optional<Supplier> findByPhone(String phone) {
        return jdbc.queryOne(BASE_SELECT + " WHERE phone = ?", MAPPER, phone);
    }

    public List<Supplier> findAllActive() {
        return jdbc.queryList(BASE_SELECT + " WHERE is_active = TRUE ORDER BY name ASC", MAPPER);
    }

    public PageResult<Supplier> search(String keyword, boolean activeOnly, int page, int size) {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> params = new ArrayList<>();

        if (activeOnly) {
            where.append(" AND is_active = TRUE");
        }
        if (keyword != null && !keyword.isBlank()) {
            String like = "%" + keyword.trim().toLowerCase() + "%";
            where.append(" AND (LOWER(code) LIKE ? OR LOWER(name) LIKE ? OR phone LIKE ?)");
            params.add(like);
            params.add(like);
            params.add(like);
        }

        long total = jdbc.queryForLong("SELECT COUNT(*) FROM suppliers" + where, params.toArray());

        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(size);
        pageParams.add(page * size);

        List<Supplier> items = jdbc.queryList(
                BASE_SELECT + where + " ORDER BY id ASC LIMIT ? OFFSET ?",
                MAPPER,
                pageParams.toArray()
        );
        return new PageResult<>(items, total, page, size);
    }

    public String nextSupplierCode() {
        long nextNum = jdbc.queryForLong(
                "SELECT COALESCE(MAX(CAST(SUBSTRING(code, 4) AS UNSIGNED)), 0) + 1 FROM suppliers WHERE code REGEXP '^NCC[0-9]+$'"
        );
        return String.format("NCC%02d", nextNum);
    }

    public long create(String code, String name, String phone, String address) {
        String sql = "INSERT INTO suppliers (code, name, phone, address) VALUES (?, ?, ?, ?)";
        return jdbc.insertAndReturnKey(sql, code, name, phone, address);
    }

    public int update(long id, String name, String phone, String address, boolean active) {
        String sql = "UPDATE suppliers SET name = ?, phone = ?, address = ?, is_active = ? WHERE id = ?";
        return jdbc.update(sql, name, phone, address, active, id);
    }

    public int setActive(long id, boolean active) {
        return jdbc.update("UPDATE suppliers SET is_active = ? WHERE id = ?", active, id);
    }

    public boolean isReferenced(long id) {
        return jdbc.queryForLong("SELECT COUNT(*) FROM purchase_orders WHERE supplier_id = ?", id) > 0;
    }

    public int deleteById(long id) {
        return jdbc.update("DELETE FROM suppliers WHERE id = ?", id);
    }
}
