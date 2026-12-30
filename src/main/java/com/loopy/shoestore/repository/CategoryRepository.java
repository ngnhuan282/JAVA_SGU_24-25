package com.loopy.shoestore.repository;

import com.loopy.shoestore.domain.Category;

import java.util.List;
import java.util.Optional;

public class CategoryRepository {

    private static final RowMapper<Category> MAPPER = rs -> new Category(
            rs.getLong("id"),
            rs.getString("name"),
            rs.getBoolean("is_active"),
            JdbcHelper.toLocalDateTime(rs.getTimestamp("created_at")),
            JdbcHelper.toLocalDateTime(rs.getTimestamp("updated_at"))
    );

    private final JdbcHelper jdbc;

    public CategoryRepository(JdbcHelper jdbc) {
        this.jdbc = jdbc;
    }

    public List<Category> findAll(boolean activeOnly) {
        String sql = activeOnly
                ? "SELECT id, name, is_active, created_at, updated_at FROM categories WHERE is_active = TRUE ORDER BY name ASC"
                : "SELECT id, name, is_active, created_at, updated_at FROM categories ORDER BY name ASC";
        return jdbc.queryList(sql, MAPPER);
    }

    public Optional<Category> findById(long id) {
        return jdbc.queryOne(
                "SELECT id, name, is_active, created_at, updated_at FROM categories WHERE id = ?",
                MAPPER,
                id
        );
    }

    public Optional<Category> findByNameIgnoreCase(String name) {
        return jdbc.queryOne(
                "SELECT id, name, is_active, created_at, updated_at FROM categories WHERE LOWER(name) = LOWER(?)",
                MAPPER,
                name
        );
    }

    public long create(String name) {
        return jdbc.insertAndReturnKey("INSERT INTO categories (name) VALUES (?)", name);
    }

    public int update(long id, String name, boolean active) {
        return jdbc.update(
                "UPDATE categories SET name = ?, is_active = ? WHERE id = ?",
                name, active, id
        );
    }

    public int setActive(long id, boolean active) {
        return jdbc.update("UPDATE categories SET is_active = ? WHERE id = ?", active, id);
    }
}
