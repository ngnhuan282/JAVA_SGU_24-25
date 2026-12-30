package com.loopy.shoestore.repository;

import com.loopy.shoestore.common.PageResult;
import com.loopy.shoestore.domain.ProductVariant;
import com.loopy.shoestore.domain.VariantFilter;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class ProductVariantRepository {

    private static final String BASE_SELECT = """
            SELECT v.id, v.product_id, p.code AS product_code, p.name AS product_name,
                   p.image_path AS product_image_path,
                   b.name AS brand_name, c.name AS category_name,
                   v.sku, v.barcode, v.color, v.size,
                   v.cost_price, v.selling_price, v.stock_quantity, v.min_stock_threshold,
                   v.version, v.is_active, v.created_at, v.updated_at
            FROM product_variants v
            JOIN products p ON p.id = v.product_id
            JOIN brands b ON b.id = p.brand_id
            JOIN categories c ON c.id = p.category_id
            """;

    private static final RowMapper<ProductVariant> MAPPER = rs -> new ProductVariant(
            rs.getLong("id"),
            rs.getLong("product_id"),
            rs.getString("product_code"),
            rs.getString("product_name"),
            rs.getString("brand_name"),
            rs.getString("category_name"),
            rs.getString("sku"),
            rs.getString("barcode"),
            rs.getString("color"),
            rs.getInt("size"),
            rs.getBigDecimal("cost_price"),
            rs.getBigDecimal("selling_price"),
            rs.getInt("stock_quantity"),
            rs.getInt("min_stock_threshold"),
            rs.getLong("version"),
            rs.getBoolean("is_active"),
            JdbcHelper.toLocalDateTime(rs.getTimestamp("created_at")),
            JdbcHelper.toLocalDateTime(rs.getTimestamp("updated_at")),
            rs.getString("product_image_path")
    );

    private final JdbcHelper jdbc;

    public ProductVariantRepository(JdbcHelper jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<ProductVariant> findById(long id) {
        return jdbc.queryOne(BASE_SELECT + " WHERE v.id = ?", MAPPER, id);
    }

    /**
     * Acquires an InnoDB row-level exclusive lock on the variant row only (OF v)
     * inside an active transaction to serialize stock mutations without locking parent catalog tables.
     */
    public Optional<ProductVariant> findByIdForUpdate(long id) {
        return jdbc.queryOne(BASE_SELECT + " WHERE v.id = ? FOR UPDATE OF v", MAPPER, id);
    }

    public Optional<ProductVariant> findBySku(String sku) {
        return jdbc.queryOne(BASE_SELECT + " WHERE LOWER(v.sku) = LOWER(?)", MAPPER, sku);
    }

    public Optional<ProductVariant> findByBarcode(String barcode) {
        return jdbc.queryOne(BASE_SELECT + " WHERE v.barcode = ?", MAPPER, barcode);
    }

    public Optional<ProductVariant> findBySkuOrBarcode(String code) {
        return jdbc.queryOne(BASE_SELECT + " WHERE LOWER(v.sku) = LOWER(?) OR v.barcode = ?", MAPPER, code, code);
    }

    public List<ProductVariant> findByProductId(long productId, boolean activeOnly) {
        String sql = BASE_SELECT + " WHERE v.product_id = ?" + (activeOnly ? " AND v.is_active = TRUE" : "")
                + " ORDER BY v.color ASC, v.size ASC";
        return jdbc.queryList(sql, MAPPER, productId);
    }

    public List<ProductVariant> findLowStock() {
        String sql = BASE_SELECT + " WHERE v.is_active = TRUE AND p.is_active = TRUE AND v.stock_quantity <= v.min_stock_threshold"
                + " ORDER BY v.stock_quantity ASC, p.name ASC";
        return jdbc.queryList(sql, MAPPER);
    }

    public boolean existsByProductColorSize(long productId, String color, int size) {
        long count = jdbc.queryForLong(
                "SELECT COUNT(*) FROM product_variants WHERE product_id = ? AND LOWER(color) = LOWER(?) AND size = ?",
                productId, color, size
        );
        return count > 0;
    }

    public PageResult<ProductVariant> search(VariantFilter filter, int page, int size) {
        VariantFilter f = filter == null ? VariantFilter.defaultActive() : filter;
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> params = new ArrayList<>();

        if (f.activeOnly()) {
            where.append(" AND v.is_active = TRUE AND p.is_active = TRUE");
        }
        if (f.keyword() != null && !f.keyword().isBlank()) {
            String like = "%" + f.keyword().trim().toLowerCase() + "%";
            where.append(" AND (LOWER(v.sku) LIKE ? OR LOWER(v.barcode) LIKE ? OR LOWER(p.name) LIKE ? OR LOWER(p.code) LIKE ? OR LOWER(b.name) LIKE ?)");
            params.add(like);
            params.add(like);
            params.add(like);
            params.add(like);
            params.add(like);
        }
        if (f.productId() != null) {
            where.append(" AND v.product_id = ?");
            params.add(f.productId());
        }
        if (f.brandId() != null) {
            where.append(" AND p.brand_id = ?");
            params.add(f.brandId());
        }
        if (f.categoryId() != null) {
            where.append(" AND p.category_id = ?");
            params.add(f.categoryId());
        }
        if (f.color() != null && !f.color().isBlank()) {
            where.append(" AND LOWER(v.color) = LOWER(?)");
            params.add(f.color().trim());
        }
        if (f.size() != null) {
            where.append(" AND v.size = ?");
            params.add(f.size());
        }
        if (f.minPrice() != null) {
            where.append(" AND v.selling_price >= ?");
            params.add(f.minPrice());
        }
        if (f.maxPrice() != null) {
            where.append(" AND v.selling_price <= ?");
            params.add(f.maxPrice());
        }
        if (f.lowStockOnly()) {
            where.append(" AND v.stock_quantity <= v.min_stock_threshold");
        }
        if (f.inStockOnly()) {
            where.append(" AND v.stock_quantity > 0");
        }

        String countSql = """
                SELECT COUNT(*)
                FROM product_variants v
                JOIN products p ON p.id = v.product_id
                JOIN brands b ON b.id = p.brand_id
                JOIN categories c ON c.id = p.category_id
                """ + where;
        long total = jdbc.queryForLong(countSql, params.toArray());

        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(size);
        pageParams.add(page * size);

        String dataSql = BASE_SELECT + where + " ORDER BY p.name ASC, v.color ASC, v.size ASC LIMIT ? OFFSET ?";
        List<ProductVariant> items = jdbc.queryList(dataSql, MAPPER, pageParams.toArray());
        return new PageResult<>(items, total, page, size);
    }

    public long create(long productId, String sku, String barcode, String color, int size,
                       BigDecimal costPrice, BigDecimal sellingPrice, int initialStock, int minStockThreshold) {
        String sql = """
                INSERT INTO product_variants
                    (product_id, sku, barcode, color, size, cost_price, selling_price, stock_quantity, min_stock_threshold)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        return jdbc.insertAndReturnKey(
                sql, productId, sku, barcode, color, size, costPrice, sellingPrice, initialStock, minStockThreshold
        );
    }

    public int updateDetails(long id, BigDecimal costPrice, BigDecimal sellingPrice, int minStockThreshold, boolean active) {
        String sql = """
                UPDATE product_variants
                SET cost_price = ?, selling_price = ?, min_stock_threshold = ?, is_active = ?, version = version + 1
                WHERE id = ?
                """;
        return jdbc.update(sql, costPrice, sellingPrice, minStockThreshold, active, id);
    }

    public int setActive(long id, boolean active) {
        return jdbc.update("UPDATE product_variants SET is_active = ?, version = version + 1 WHERE id = ?", active, id);
    }

    public boolean isReferenced(long id) {
        long refs = jdbc.queryForLong(
                """
                SELECT (SELECT COUNT(*) FROM order_items WHERE variant_id = ?)
                     + (SELECT COUNT(*) FROM purchase_order_items WHERE variant_id = ?)
                     + (SELECT COUNT(*) FROM stock_movements WHERE variant_id = ?)
                """,
                id, id, id
        );
        return refs > 0;
    }

    public int deleteById(long id) {
        return jdbc.update("DELETE FROM product_variants WHERE id = ?", id);
    }

    /**
     * Atomically decrements stock with optimistic version + non-negative stock guard.
     * Returns 1 on success, or 0 if stock is insufficient or a concurrent update occurred.
     */
    public int decrementStockAtomic(long id, int quantity, long expectedVersion) {
        String sql = """
                UPDATE product_variants
                SET stock_quantity = stock_quantity - ?, version = version + 1
                WHERE id = ? AND stock_quantity >= ? AND version = ?
                """;
        return jdbc.update(sql, quantity, id, quantity, expectedVersion);
    }

    /**
     * Atomically increments stock and optionally updates weighted-average cost price.
     */
    public int incrementStockAndCostPrice(long id, int addedQty, BigDecimal newCostPrice) {
        String sql = """
                UPDATE product_variants
                SET stock_quantity = stock_quantity + ?, cost_price = ?, version = version + 1
                WHERE id = ?
                """;
        return jdbc.update(sql, addedQty, newCostPrice, id);
    }

    public int incrementStock(long id, int addedQty) {
        String sql = """
                UPDATE product_variants
                SET stock_quantity = stock_quantity + ?, version = version + 1
                WHERE id = ?
                """;
        return jdbc.update(sql, addedQty, id);
    }
}
