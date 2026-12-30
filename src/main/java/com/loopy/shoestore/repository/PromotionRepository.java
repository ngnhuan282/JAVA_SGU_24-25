package com.loopy.shoestore.repository;

import com.loopy.shoestore.domain.DiscountType;
import com.loopy.shoestore.domain.Promotion;
import com.loopy.shoestore.domain.PromotionScope;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class PromotionRepository {

    private static final String BASE_SELECT = """
            SELECT id, code, name, scope, discount_type, discount_value,
                   min_order_amount, max_discount_amount, usage_limit, used_count,
                   start_date, end_date, is_active, created_at, updated_at
            FROM promotions
            """;

    private final JdbcHelper jdbc;

    public PromotionRepository(JdbcHelper jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Promotion> findById(long id) {
        return jdbc.queryOne(BASE_SELECT + " WHERE id = ?", this::mapRow, id)
                .map(this::attachProductIds);
    }

    public Optional<Promotion> findByCode(String code) {
        return jdbc.queryOne(BASE_SELECT + " WHERE LOWER(code) = LOWER(?)", this::mapRow, code)
                .map(this::attachProductIds);
    }

    public List<Promotion> search(String keyword, PromotionScope scope, boolean activeOnly) {
        StringBuilder sql = new StringBuilder(BASE_SELECT + " WHERE 1=1");
        List<Object> params = new ArrayList<>();
        if (activeOnly) {
            sql.append(" AND is_active = TRUE");
        }
        if (scope != null) {
            sql.append(" AND scope = ?");
            params.add(scope);
        }
        if (keyword != null && !keyword.isBlank()) {
            String like = "%" + keyword.trim().toLowerCase() + "%";
            sql.append(" AND (LOWER(code) LIKE ? OR LOWER(name) LIKE ?)");
            params.add(like);
            params.add(like);
        }
        sql.append(" ORDER BY created_at DESC, id DESC");
        return jdbc.queryList(sql.toString(), this::mapRow, params.toArray())
                .stream()
                .map(this::attachProductIds)
                .toList();
    }

    public List<Promotion> findActiveProductPromotions(long productId, LocalDateTime now) {
        String sql = """
                SELECT p.id, p.code, p.name, p.scope, p.discount_type, p.discount_value,
                       p.min_order_amount, p.max_discount_amount, p.usage_limit, p.used_count,
                       p.start_date, p.end_date, p.is_active, p.created_at, p.updated_at
                FROM promotions p
                JOIN promotion_products pp ON pp.promotion_id = p.id
                WHERE pp.product_id = ?
                  AND p.scope = 'PRODUCT'
                  AND p.is_active = TRUE
                  AND p.start_date <= ?
                  AND p.end_date >= ?
                  AND (p.usage_limit IS NULL OR p.used_count < p.usage_limit)
                """;
        return jdbc.queryList(sql, this::mapRow, productId, now, now);
    }

    public List<Promotion> findActiveOrderVouchers(LocalDateTime now) {
        String sql = BASE_SELECT + """
                WHERE scope = 'ORDER'
                  AND is_active = TRUE
                  AND start_date <= ?
                  AND end_date >= ?
                  AND (usage_limit IS NULL OR used_count < usage_limit)
                ORDER BY end_date ASC
                """;
        return jdbc.queryList(sql, this::mapRow, now, now);
    }

    public long create(String code, String name, PromotionScope scope, DiscountType discountType,
                       BigDecimal discountValue, BigDecimal minOrderAmount, BigDecimal maxDiscountAmount,
                       Integer usageLimit, LocalDateTime startDate, LocalDateTime endDate) {
        String sql = """
                INSERT INTO promotions
                    (code, name, scope, discount_type, discount_value, min_order_amount,
                     max_discount_amount, usage_limit, start_date, end_date)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        return jdbc.insertAndReturnKey(
                sql, code, name, scope, discountType, discountValue,
                minOrderAmount, maxDiscountAmount, usageLimit, startDate, endDate
        );
    }

    public int update(long id, String name, PromotionScope scope, DiscountType discountType,
                      BigDecimal discountValue, BigDecimal minOrderAmount, BigDecimal maxDiscountAmount,
                      Integer usageLimit, LocalDateTime startDate, LocalDateTime endDate, boolean active) {
        String sql = """
                UPDATE promotions
                SET name = ?, scope = ?, discount_type = ?, discount_value = ?, min_order_amount = ?,
                    max_discount_amount = ?, usage_limit = ?, start_date = ?, end_date = ?, is_active = ?
                WHERE id = ?
                """;
        return jdbc.update(
                sql, name, scope, discountType, discountValue, minOrderAmount,
                maxDiscountAmount, usageLimit, startDate, endDate, active, id
        );
    }

    public void replaceProductTargets(long promotionId, List<Long> productIds) {
        jdbc.update("DELETE FROM promotion_products WHERE promotion_id = ?", promotionId);
        if (productIds == null || productIds.isEmpty()) {
            return;
        }
        for (Long productId : productIds) {
            jdbc.update("INSERT INTO promotion_products (promotion_id, product_id) VALUES (?, ?)", promotionId, productId);
        }
    }

    /**
     * Atomically consumes 1 usage slot for a voucher, preventing over-redemption under concurrency.
     */
    public int incrementUsedCountAtomic(long promotionId) {
        String sql = """
                UPDATE promotions
                SET used_count = used_count + 1
                WHERE id = ? AND is_active = TRUE AND (usage_limit IS NULL OR used_count < usage_limit)
                """;
        return jdbc.update(sql, promotionId);
    }

    public int decrementUsedCount(long promotionId) {
        return jdbc.update("UPDATE promotions SET used_count = GREATEST(0, used_count - 1) WHERE id = ?", promotionId);
    }

    public int setActive(long id, boolean active) {
        return jdbc.update("UPDATE promotions SET is_active = ? WHERE id = ?", active, id);
    }

    public boolean isReferenced(long id) {
        return jdbc.queryForLong("SELECT COUNT(*) FROM orders WHERE promotion_id = ?", id) > 0;
    }

    public int deleteById(long id) {
        jdbc.update("DELETE FROM promotion_products WHERE promotion_id = ?", id);
        return jdbc.update("DELETE FROM promotions WHERE id = ?", id);
    }

    private Promotion attachProductIds(Promotion promo) {
        if (promo.scope() != PromotionScope.PRODUCT) {
            return promo;
        }
        List<Long> productIds = jdbc.queryList(
                "SELECT product_id FROM promotion_products WHERE promotion_id = ? ORDER BY product_id ASC",
                rs -> rs.getLong("product_id"),
                promo.id()
        );
        return new Promotion(
                promo.id(), promo.code(), promo.name(), promo.scope(), promo.discountType(),
                promo.discountValue(), promo.minOrderAmount(), promo.maxDiscountAmount(),
                promo.usageLimit(), promo.usedCount(), promo.startDate(), promo.endDate(),
                promo.active(), productIds, promo.createdAt(), promo.updatedAt()
        );
    }

    private Promotion mapRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Promotion(
                rs.getLong("id"),
                rs.getString("code"),
                rs.getString("name"),
                PromotionScope.valueOf(rs.getString("scope")),
                DiscountType.valueOf(rs.getString("discount_type")),
                rs.getBigDecimal("discount_value"),
                rs.getBigDecimal("min_order_amount"),
                rs.getBigDecimal("max_discount_amount"),
                rs.getObject("usage_limit", Integer.class),
                rs.getInt("used_count"),
                JdbcHelper.toLocalDateTime(rs.getTimestamp("start_date")),
                JdbcHelper.toLocalDateTime(rs.getTimestamp("end_date")),
                rs.getBoolean("is_active"),
                List.of(),
                JdbcHelper.toLocalDateTime(rs.getTimestamp("created_at")),
                JdbcHelper.toLocalDateTime(rs.getTimestamp("updated_at"))
        );
    }
}
