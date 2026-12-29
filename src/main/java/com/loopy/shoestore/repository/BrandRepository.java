package com.loopy.shoestore.repository;

import com.loopy.shoestore.domain.Brand;

import java.util.List;
import java.util.Optional;

public class BrandRepository {

    private static final RowMapper<Brand> MAPPER = rs -> new Brand(
            rs.getLong("id"),
            rs.getString("name"),
            rs.getBoolean("is_active"),
            JdbcHelper.toLocalDateTime(rs.getTimestamp("created_at")),
            JdbcHelper.toLocalDateTime(rs.getTimestamp("updated_at"))
    );

    private final JdbcHelper jdbc;

    public BrandRepository(JdbcHelper jdbc) {
        this.jdbc = jdbc;
    }

    public List<Brand> findAll(boolean activeOnly) {
        String sql = activeOnly
                ? "SELECT id, name, is_active, created_at, updated_at FROM brands WHERE is_active = TRUE ORDER BY name ASC"
                : "SELECT id, name, is_active, created_at, updated_at FROM brands ORDER BY name ASC";
        return jdbc.queryList(sql, MAPPER);
    }

    public Optional<Brand> findById(long id) {
        return jdbc.queryOne(
                "SELECT id, name, is_active, created_at, updated_at FROM brands WHERE id = ?",
                MAPPER,
                id
        );
    }

    public Optional<Brand> findByNameIgnoreCase(String name) {
        return jdbc.queryOne(
                "SELECT id, name, is_active, created_at, updated_at FROM brands WHERE LOWER(name) = LOWER(?)",
                MAPPER,
                name
        );
    }

    public long create(String name) {
        return jdbc.insertAndReturnKey("INSERT INTO brands (name) VALUES (?)", name);
    }

    public int update(long id, String name, boolean active) {
        return jdbc.update(
                "UPDATE brands SET name = ?, is_active = ? WHERE id = ?",
                name, active, id
        );
    }

    public int setActive(long id, boolean active) {
        return jdbc.update("UPDATE brands SET is_active = ? WHERE id = ?", active, id);
    }
}
