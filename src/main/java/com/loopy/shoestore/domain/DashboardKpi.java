package com.loopy.shoestore.domain;

import java.math.BigDecimal;

/**
 * Live dashboard KPI snapshot computed directly from MySQL (replaces all legacy hardcoded numbers).
 */
public record DashboardKpi(
        BigDecimal todayRevenue,
        int todayOrders,
        BigDecimal monthRevenue,
        BigDecimal monthGrossProfit,
        int monthOrders,
        int activeSkuCount,
        int totalStockUnits,
        BigDecimal inventoryCostValue,
        int lowStockSkuCount,
        int activeCustomerCount,
        int activeEmployeeCount
) {
}
