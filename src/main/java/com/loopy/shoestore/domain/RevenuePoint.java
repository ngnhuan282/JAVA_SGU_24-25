package com.loopy.shoestore.domain;

import java.math.BigDecimal;

/**
 * Time-bucketed financial performance point (daily or monthly).
 */
public record RevenuePoint(
        String label,
        BigDecimal revenue,
        BigDecimal cogs,
        BigDecimal grossProfit,
        BigDecimal importExpense,
        int orderCount
) {
}
