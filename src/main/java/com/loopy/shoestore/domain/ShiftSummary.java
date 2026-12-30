package com.loopy.shoestore.domain;

import java.math.BigDecimal;

/**
 * Live or finalized financial reconciliation snapshot for a cashier shift.
 */
public record ShiftSummary(
        CashShift shift,
        int completedOrders,
        int cancelledOrders,
        BigDecimal cashSales,
        BigDecimal bankTransferSales,
        BigDecimal cardSales,
        BigDecimal totalRevenue,
        BigDecimal expectedCash
) {
}
