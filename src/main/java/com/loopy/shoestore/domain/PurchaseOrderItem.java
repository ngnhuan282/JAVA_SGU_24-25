package com.loopy.shoestore.domain;

import java.math.BigDecimal;

public record PurchaseOrderItem(
        long id,
        long purchaseOrderId,
        long variantId,
        String sku,
        String productName,
        String color,
        int size,
        int quantity,
        BigDecimal importPrice,
        BigDecimal lineTotal
) {
}
