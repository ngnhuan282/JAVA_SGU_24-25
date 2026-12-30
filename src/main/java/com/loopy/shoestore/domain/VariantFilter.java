package com.loopy.shoestore.domain;

import java.math.BigDecimal;

/**
 * Multi-criteria filter for querying shoe variants.
 */
public record VariantFilter(
        String keyword,
        Long productId,
        Long brandId,
        Long categoryId,
        String color,
        Integer size,
        BigDecimal minPrice,
        BigDecimal maxPrice,
        boolean lowStockOnly,
        boolean inStockOnly,
        boolean activeOnly
) {
    public static VariantFilter defaultActive() {
        return new VariantFilter(null, null, null, null, null, null, null, null, false, false, true);
    }
}
