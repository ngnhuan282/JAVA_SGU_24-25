package com.loopy.shoestore.domain;

import java.math.BigDecimal;

public record OrderItem(
        long id,
        long orderId,
        long variantId,
        String sku,
        String productName,
        String color,
        int size,
        int quantity,
        BigDecimal unitPrice,
        BigDecimal costPriceSnapshot,
        BigDecimal discountAmount,
        BigDecimal lineTotal
) {
    public BigDecimal grossProfit() {
        return lineTotal.subtract(costPriceSnapshot.multiply(BigDecimal.valueOf(quantity)));
    }
}
