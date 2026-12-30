package com.loopy.shoestore.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;

public record Promotion(
        long id,
        String code,
        String name,
        PromotionScope scope,
        DiscountType discountType,
        BigDecimal discountValue,
        BigDecimal minOrderAmount,
        BigDecimal maxDiscountAmount,
        Integer usageLimit,
        int usedCount,
        LocalDateTime startDate,
        LocalDateTime endDate,
        boolean active,
        List<Long> productIds,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public Promotion {
        productIds = productIds == null ? List.of() : List.copyOf(productIds);
    }

    public boolean isValidAt(LocalDateTime now) {
        if (!active) {
            return false;
        }
        if (now.isBefore(startDate) || now.isAfter(endDate)) {
            return false;
        }
        return usageLimit == null || usedCount < usageLimit;
    }

    /**
     * Calculates discount amount for a base amount, applying maxDiscountAmount cap and never exceeding baseAmount.
     */
    public BigDecimal calculateDiscount(BigDecimal baseAmount) {
        if (baseAmount == null || baseAmount.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal rawDiscount;
        if (discountType == DiscountType.PERCENT) {
            rawDiscount = baseAmount.multiply(discountValue)
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            if (maxDiscountAmount != null && rawDiscount.compareTo(maxDiscountAmount) > 0) {
                rawDiscount = maxDiscountAmount;
            }
        } else {
            rawDiscount = discountValue;
        }
        if (rawDiscount.compareTo(baseAmount) > 0) {
            rawDiscount = baseAmount;
        }
        return rawDiscount.setScale(2, RoundingMode.HALF_UP);
    }
}
