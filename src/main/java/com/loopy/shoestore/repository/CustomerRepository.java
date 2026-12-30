package com.loopy.shoestore.repository;

import com.loopy.shoestore.common.PageResult;
import com.loopy.shoestore.domain.Customer;
import com.loopy.shoestore.domain.CustomerTier;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class CustomerRepository {

    private static final String BASE_SELECT = """
            SELECT id, code, full_name, phone, address, loyalty_points, tier, is_active, created_at, updated_at
            FROM customers
            """;

    private static final RowMapper<Customer> MAPPER = rs -> new Customer(
            rs.getLong("id"),
            rs.getString("code"),
            rs.getString("full_name"),
            rs.getString("phone"),
            rs.getString("address"),
            rs.getInt("loyalty_points"),
            CustomerTier.valueOf(rs.getString("tier")),
            rs.getBoolean("is_active"),
            JdbcHelper.toLocalDateTime(rs.getTimestamp("created_at")),
            JdbcHelper.toLocalDateTime(rs.getTimestamp("updated_at"))
    );

    private final JdbcHelper jdbc;

    public CustomerRepository(JdbcHelper jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Customer> findById(long id) {
        return jdbc.queryOne(BASE_SELECT + " WHERE id = ?", MAPPER, id);
    }

    public Optional<Customer> findByCode(String code) {
        return jdbc.queryOne(BASE_SELECT + " WHERE code = ?", MAPPER, code);
    }

    public Optional<Customer> findByPhone(String phone) {
        return jdbc.queryOne(BASE_SELECT + " WHERE phone = ?", MAPPER, phone);
    }

    public PageResult<Customer> search(String keyword, CustomerTier tier, boolean activeOnly, int page, int size) {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> params = new ArrayList<>();

        if (activeOnly) {
            where.append(" AND is_active = TRUE");
        }
        if (keyword != null && !keyword.isBlank()) {
            String like = "%" + keyword.trim().toLowerCase() + "%";
            where.append(" AND (LOWER(code) LIKE ? OR LOWER(full_name) LIKE ? OR phone LIKE ?)");
            params.add(like);
            params.add(like);
            params.add(like);
        }
        if (tier != null) {
            where.append(" AND tier = ?");
            params.add(tier);
        }

        long total = jdbc.queryForLong("SELECT COUNT(*) FROM customers" + where, params.toArray());

        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(size);
        pageParams.add(page * size);

        List<Customer> items = jdbc.queryList(
                BASE_SELECT + where + " ORDER BY id DESC LIMIT ? OFFSET ?",
                MAPPER,
                pageParams.toArray()
        );
        return new PageResult<>(items, total, page, size);
    }

    public String nextCustomerCode() {
        long nextNum = jdbc.queryForLong(
                "SELECT COALESCE(MAX(CAST(SUBSTRING(code, 3) AS UNSIGNED)), 0) + 1 FROM customers WHERE code REGEXP '^KH[0-9]+$'"
        );
        return String.format("KH%03d", nextNum);
    }

    public long create(String code, String fullName, String phone, String address) {
        String sql = "INSERT INTO customers (code, full_name, phone, address) VALUES (?, ?, ?, ?)";
        return jdbc.insertAndReturnKey(sql, code, fullName, phone, address);
    }

    public int update(long id, String fullName, String phone, String address, boolean active) {
        String sql = "UPDATE customers SET full_name = ?, phone = ?, address = ?, is_active = ? WHERE id = ?";
        return jdbc.update(sql, fullName, phone, address, active, id);
    }

    public int updateLoyalty(long id, int newPoints, CustomerTier newTier) {
        return jdbc.update("UPDATE customers SET loyalty_points = ?, tier = ? WHERE id = ?", newPoints, newTier, id);
    }

    public int setActive(long id, boolean active) {
        return jdbc.update("UPDATE customers SET is_active = ? WHERE id = ?", active, id);
    }

    public boolean isReferenced(long id) {
        return jdbc.queryForLong("SELECT COUNT(*) FROM orders WHERE customer_id = ?", id) > 0;
    }

    public int deleteById(long id) {
        return jdbc.update("DELETE FROM customers WHERE id = ?", id);
    }
}
