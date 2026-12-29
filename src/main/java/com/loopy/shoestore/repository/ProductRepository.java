package com.loopy.shoestore.repository;

import com.loopy.shoestore.common.PageResult;
import com.loopy.shoestore.domain.Product;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class ProductRepository {

    private static final String BASE_SELECT = """
            SELECT p.id, p.code, p.name, p.brand_id, b.name AS brand_name,
                   p.category_id, c.name AS category_name, p.material, p.style,
                   p.description, p.image_path, p.is_active, p.created_at, p.updated_at
            FROM products p
            JOIN brands b ON b.id = p.brand_id
            JOIN categories c ON c.id = p.category_id
            """;

    private static final RowMapper<Product> MAPPER = rs -> new Product(
            rs.getLong("id"),
            rs.getString("code"),
            rs.getString("name"),
            rs.getLong("brand_id"),
            rs.getString("brand_name"),
            rs.getLong("category_id"),
            rs.getString("category_name"),
            rs.getString("material"),
            rs.getString("style"),
            rs.getString("description"),
            rs.getString("image_path"),
            rs.getBoolean("is_active"),
            JdbcHelper.toLocalDateTime(rs.getTimestamp("created_at")),
            JdbcHelper.toLocalDateTime(rs.getTimestamp("updated_at"))
    );

    private final JdbcHelper jdbc;

    public ProductRepository(JdbcHelper jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Product> findById(long id) {
        return jdbc.queryOne(BASE_SELECT + " WHERE p.id = ?", MAPPER, id);
    }

    public Optional<Product> findByCode(String code) {
        return jdbc.queryOne(BASE_SELECT + " WHERE p.code = ?", MAPPER, code);
    }

    public PageResult<Product> search(String keyword, Long brandId, Long categoryId, boolean activeOnly, int page, int size) {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> params = new ArrayList<>();

        if (activeOnly) {
            where.append(" AND p.is_active = TRUE");
        }
        if (keyword != null && !keyword.isBlank()) {
            String like = "%" + keyword.trim().toLowerCase() + "%";
            where.append(" AND (LOWER(p.code) LIKE ? OR LOWER(p.name) LIKE ? OR LOWER(b.name) LIKE ?)");
            params.add(like);
            params.add(like);
            params.add(like);
        }
        if (brandId != null) {
            where.append(" AND p.brand_id = ?");
            params.add(brandId);
        }
        if (categoryId != null) {
            where.append(" AND p.category_id = ?");
            params.add(categoryId);
        }

        String countSql = "SELECT COUNT(*) FROM products p JOIN brands b ON b.id = p.brand_id JOIN categories c ON c.id = p.category_id" + where;
        long total = jdbc.queryForLong(countSql, params.toArray());

        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(size);
        pageParams.add(page * size);

        String dataSql = BASE_SELECT + where + " ORDER BY p.id DESC LIMIT ? OFFSET ?";
        List<Product> items = jdbc.queryList(dataSql, MAPPER, pageParams.toArray());
        return new PageResult<>(items, total, page, size);
    }

    public String nextProductCode() {
        long nextNum = jdbc.queryForLong(
                "SELECT COALESCE(MAX(CAST(SUBSTRING(code, 3) AS UNSIGNED)), 0) + 1 FROM products WHERE code REGEXP '^SP[0-9]+$'"
        );
        return String.format("SP%03d", nextNum);
    }

    public long create(String code, String name, long brandId, long categoryId,
                       String material, String style, String description, String imagePath) {
        String sql = """
                INSERT INTO products (code, name, brand_id, category_id, material, style, description, image_path)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """;
        return jdbc.insertAndReturnKey(sql, code, name, brandId, categoryId, material, style, description, imagePath);
    }

    public int update(long id, String name, long brandId, long categoryId,
                      String material, String style, String description, String imagePath, boolean active) {
        String sql = """
                UPDATE products
                SET name = ?, brand_id = ?, category_id = ?, material = ?, style = ?,
                    description = ?, image_path = ?, is_active = ?
                WHERE id = ?
                """;
        return jdbc.update(sql, name, brandId, categoryId, material, style, description, imagePath, active, id);
    }

    public int setActive(long id, boolean active) {
        return jdbc.update("UPDATE products SET is_active = ? WHERE id = ?", active, id);
    }
}
