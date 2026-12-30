package com.loopy.shoestore.domain;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record ProductVariant(
        long id,
        long productId,
        String productCode,
        String productName,
        String brandName,
        String categoryName,
        String sku,
        String barcode,
        String color,
        int size,
        BigDecimal costPrice,
        BigDecimal sellingPrice,
        int stockQuantity,
        int minStockThreshold,
        long version,
        boolean active,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        String productImagePath
) {
    /**
     * Backwards-compatible constructor without productImagePath.
     */
    public ProductVariant(
            long id, long productId, String productCode, String productName,
            String brandName, String categoryName, String sku, String barcode,
            String color, int size, BigDecimal costPrice, BigDecimal sellingPrice,
            int stockQuantity, int minStockThreshold, long version, boolean active,
            LocalDateTime createdAt, LocalDateTime updatedAt
    ) {
        this(id, productId, productCode, productName, brandName, categoryName, sku, barcode,
                color, size, costPrice, sellingPrice, stockQuantity, minStockThreshold,
                version, active, createdAt, updatedAt, null);
    }

    public boolean isLowStock() {
        return active && stockQuantity <= minStockThreshold;
    }
}
